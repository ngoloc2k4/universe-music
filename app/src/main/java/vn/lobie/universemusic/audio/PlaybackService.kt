package vn.lobie.universemusic.audio

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import vn.lobie.universemusic.R
import vn.lobie.universemusic.core.ApiResult
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.core.cache.ExoCache
import vn.lobie.universemusic.core.helpers.LogHelper
import vn.lobie.universemusic.core.helpers.LogHelper.printe
import vn.lobie.universemusic.core.helpers.UniverseHelper
import vn.lobie.universemusic.core.managers.PlayerManager
import vn.lobie.universemusic.core.youtube.YoutubeStatsTracker
import vn.lobie.universemusic.data.repositories.DatastoreRepository
import vn.lobie.universemusic.data.repositories.PlaylistRepository
import vn.lobie.universemusic.data.repositories.SongRepository
import vn.lobie.universemusic.extensions.cappedTo
import vn.lobie.universemusic.extensions.isAvailable
import vn.lobie.universemusic.models.PlaybackAudioInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.uuid.Uuid

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private lateinit var sessionPlayer: Player
    private lateinit var datastoreRepository: DatastoreRepository
    private var currentAudioSessionId = C.AUDIO_SESSION_ID_UNSET
    private lateinit var songRepository: SongRepository
    private lateinit var playlistRepository: PlaylistRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private lateinit var mediaSourceFactory: UniverseMediaSourceFactory

    // Container/decoder error recovery state: one audio-only
    // fallback per track, capped consecutive skips (PlaybackRecovery).
    private var audioFallbackTrackId: String? = null

    // Track that already used its one fresh-stream retry after an
    // HTTP error status (expired signed URL). Cleared by
    // PlaybackRecovery.shouldClearFreshStreamRetry: on track
    // change, or once playback is stable well past the retry
    // point / reaches the end, so a URL expiring hours later can
    // retry anew without looping retry -> READY -> error.
    private var freshStreamRetryTrackId: String? = null
    private var freshStreamRetryPositionMs = 0L
    private var freshStreamRetryJob: kotlinx.coroutines.Job? = null
    private var consecutiveRecoverySkips = 0
    private var currentVolumePercent: Int = Constants.Player.Volume.DEFAULT_PERCENT

    private lateinit var callback: UniverseMediaLibraryCallback


    override fun onCreate() {
        super.onCreate()

        datastoreRepository = DatastoreRepository(applicationContext)
        playlistRepository = PlaylistRepository(application)
        songRepository = SongRepository(application)

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(Util.getUserAgent(this, packageName))

        val defaultDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(ExoCache.getInstance(applicationContext).cache)
            .setUpstreamDataSourceFactory(defaultDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        mediaSourceFactory =
            UniverseMediaSourceFactory(application, cacheDataSourceFactory)

        val audioOffloadPreferences =
            TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                .setIsGaplessSupportRequired(true)
                .setIsSpeedChangeSupportRequired(true)
                .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .setDeviceVolumeControlEnabled(true)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        player.preloadConfiguration =
            ExoPlayer.PreloadConfiguration(Constants.Player.PRELOAD_DURATION)

        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?
                ) {
                    PlayerManager.updatePlaybackInfo(
                        PlaybackAudioInfo(
                            format = Constants.ExoPlayer.AUDIO_MIME_MAP[format.sampleMimeType]
                                ?: format.sampleMimeType,
                            sampleRate = format.sampleRate
                                .takeIf { it != Format.NO_VALUE },
                            bitrate = format.bitrate
                                .takeIf { it != Format.NO_VALUE },
                            channelCount = format.channelCount
                                .takeIf { it != Format.NO_VALUE }
                        )
                    )
                }
            }
        )

        sessionPlayer = AlwaysAvailableSkipCommandsPlayer(player)

        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(audioOffloadPreferences)
                // Music-only by default: the merged source carries
                // video renditions, but a disabled video track is
                // neither selected nor downloaded until video mode.
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()

        serviceScope.launch {
            val settings = datastoreRepository.settings.first()
            val mode = if (settings.useAudioOffload) {
                TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
            } else {
                TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
            }
            withContext(Dispatchers.Main) {
                player.trackSelectionParameters =
                    player.trackSelectionParameters
                        .buildUpon()
                        .setAudioOffloadPreferences(
                            player.trackSelectionParameters.audioOffloadPreferences
                                .buildUpon()
                                .setAudioOffloadMode(mode)
                                .build()
                        )
                        .build()
            }
        }

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int
            ) {
                LogHelper.printd("Track transition reason=$reason id=${mediaItem?.mediaId}")
                mediaItem?.mediaId?.let { startSponsorBlockSkip(it); startCrossfadeWatch(it) }
                if (mediaItem?.mediaId != audioFallbackTrackId) {
                    // A different track gets its own one-time
                    // fallback, and the previously failed track
                    // may try video again when replayed instead
                    // of staying audio-only for the process.
                    audioFallbackTrackId = null
                    mediaSourceFactory.clearAudioOnly()
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT ||
                    mediaItem?.mediaId != freshStreamRetryTrackId
                ) {
                    // Moved on from the retried track: replaying it
                    // later earns a fresh retry instead of skipping
                    // on the first HTTP error. The retry's own
                    // same-track transition does not clear, so a
                    // failing fresh URL still cannot loop.
                    freshStreamRetryTrackId = null
                    freshStreamRetryJob?.cancel()
                }
                if (mediaItem != null && !mediaItem.isAvailable) {
                    skipToNextAvailableItem()
                    return
                }

                PlayerManager.updatePlaybackInfo(PlaybackAudioInfo())
                updateCurrentMediaItemThumbnail(mediaItem)
                val songId = mediaItem?.mediaId ?: return
                serviceScope.launch {
                    val settings = datastoreRepository.getSettings()
                    YoutubeStatsTracker.onPlaybackStarted(songId, settings)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    consecutiveRecoverySkips = 0
                    // Do NOT clear the fresh-stream retry flag on
                    // READY: retry -> READY -> HTTP error at an
                    // unbuffered point would loop forever. The
                    // watcher started by retryWithFreshStream
                    // clears it once playback is stable.
                }
                if (playbackState == Player.STATE_IDLE) {
                    YoutubeStatsTracker.stopPlaybackTracking()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                printe(
                    message = "Playback error: ${error.errorCodeName} (${error.errorCode})",
                    exception = error
                )

                val trackId = player.currentMediaItem?.mediaId
                val action = PlaybackRecovery.decide(
                    errorCode = error.errorCode,
                    videoMode = PlayerManager.videoMode.value,
                    alreadyFellBack = trackId != null &&
                        trackId == audioFallbackTrackId,
                    consecutiveSkips = consecutiveRecoverySkips,
                    alreadyRetriedFreshStream = trackId != null &&
                        trackId == freshStreamRetryTrackId,
                )
                when (action) {
                    PlaybackRecovery.Action.FALLBACK_AUDIO_ONLY ->
                        if (trackId == null || !fallbackToAudioOnly(trackId)) {
                            showErrorToast(error)
                        }
                    PlaybackRecovery.Action.RETRY_FRESH_STREAM ->
                        if (trackId == null ||
                            !retryWithFreshStream(trackId)
                        ) {
                            showErrorToast(error)
                        }
                    PlaybackRecovery.Action.SKIP_TRACK -> skipAfterError()
                    PlaybackRecovery.Action.STOP -> stopAfterError()
                    null -> showErrorToast(error)
                }
            }

            // Expose audio session ID for third-party equalizer apps
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (currentAudioSessionId == audioSessionId) {
                    return
                }

                if (currentAudioSessionId > 0) {
                    sendBroadcast(
                        Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, currentAudioSessionId)
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                        }
                    )
                }

                currentAudioSessionId = audioSessionId

                if (audioSessionId > 0) {
                    try {
                        loudnessEnhancer?.release()
                        loudnessEnhancer = null
                        loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                        applyAppVolume(currentVolumePercent)
                    } catch (e: Exception) {
                        loudnessEnhancer = null
                        printe(
                            message = "Failed to initialize LoudnessEnhancer: ${e.message}",
                            exception = e
                        )
                    }
                    sendBroadcast(
                        Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                        }
                    )
                }
            }
        })

        val intent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        callback = UniverseMediaLibraryCallback(
            service = this,
            serviceScope = serviceScope,
            datastoreRepository = datastoreRepository,
            songRepository = songRepository,
            playlistRepository = playlistRepository
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, sessionPlayer, callback)
            .setSessionActivity(pendingIntent)
            .setBitmapLoader(CacheBitmapLoader(DataSourceBitmapLoader.Builder(this).build()))
            .build()

        callback.setMediaLibrarySession(mediaLibrarySession!!)
        player.addListener(callback)

        PlayerManager.registerPlaybackService(this)
        serviceScope.launch {
            val settings = datastoreRepository.getSettings()
            withContext(Dispatchers.Main) {
                PlayerManager.setInitialVolume(settings.appVolume)
                normalizeAudio = settings.normalizeAudio
                volumeDb = settings.volumeDb
                applyAppVolume(settings.appVolume)
            }
        }
    }

    @Volatile var normalizeAudio: Boolean = true
    @Volatile var volumeDb: Int = 0

    fun applyAudioSettings(normalize: Boolean, db: Int) {
        normalizeAudio = normalize
        volumeDb = db.coerceIn(-12, 12)
        applyAppVolume(currentVolumePercent)
    }

    fun applyAppVolume(volumePercent: Int) {
        currentVolumePercent = volumePercent.coerceIn(
            Constants.Player.Volume.MIN_PERCENT,
            Constants.Player.Volume.MAX_PERCENT
        )
        // Percent volume, balancing toggle and fixed dB offset are
        // combined exactly once in VolumeLogic; the enhancer only
        // ever carries boost plus a positive dB offset.
        val output = VolumeLogic.compute(
            currentVolumePercent,
            normalizeAudio,
            volumeDb
        )
        baseVolume = output.baseVolume
        if (!::player.isInitialized) return
        applyOutputVolume()
        try {
            loudnessEnhancer?.setTargetGain(output.enhancerGainMb)
            loudnessEnhancer?.enabled = true
        } catch (e: Exception) {
            printe(
                message = "Failed to set LoudnessEnhancer target gain: ${e.message}",
                exception = e
            )
        }
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaLibrarySession? = mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        if (player == null || player.mediaItemCount == 0) {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        sponsorJob?.cancel()
        crossfadeJob?.cancel()
        fadeInJob?.cancel()
        freshStreamRetryJob?.cancel()
        PlayerManager.unregisterPlaybackService()
        try {
            loudnessEnhancer?.release()
            loudnessEnhancer = null
        } catch (_: Exception) {
        }
        mediaLibrarySession?.run {
            if (currentAudioSessionId > 0) {
                sendBroadcast(
                    Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, currentAudioSessionId)
                        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    }
                )
            }
            player.release()
            ExoCache.getInstance(applicationContext).release()
            release()
            mediaLibrarySession = null
        }
        super.onDestroy()
    }

    // Single owner of output volume: balancing/fixed-dB sets the
    // base, crossfade only multiplies a fade factor on top.
    @Volatile private var baseVolume = 1.0f
    @Volatile private var fadeFactor = 1.0f
    private fun applyOutputVolume() {
        if (::player.isInitialized) {
            player.volume = (baseVolume * fadeFactor).coerceIn(0f, 1f)
        }
    }

    private var sponsorJob: kotlinx.coroutines.Job? = null
    private var crossfadeJob: kotlinx.coroutines.Job? = null

    /**
     * Intelligent crossfade (Apple Music style): in the last
     * configured seconds (5-10s) fade the current track down and
     * move to the next track early so playback is seamless.
     */
    private var fadeInJob: kotlinx.coroutines.Job? = null

    /**
     * Track the fade-out just transitioned to, whose fade-in must
     * survive its own onMediaItemTransition. Without this, whether
     * the fade-in lived depended on callback order: a transition
     * callback arriving after the fade-in started cancelled it and
     * snapped the volume to full.
     */
    @Volatile private var pendingFadeInForId: String? = null

    private data class PlayerSnapshot(
        val mediaId: String?,
        val durationMs: Long,
        val positionMs: Long,
        val isPlaying: Boolean,
        val playWhenReady: Boolean,
        val playbackState: Int,
        val hasNext: Boolean,
        val currentIndex: Int,
        val nextIndex: Int,
        val repeatMode: Int,
    )

    private suspend fun playerSnapshot(): PlayerSnapshot =
        withContext(Dispatchers.Main) {
            PlayerSnapshot(
                mediaId = player.currentMediaItem?.mediaId,
                durationMs = player.duration,
                positionMs = player.currentPosition,
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                playbackState = player.playbackState,
                hasNext = player.hasNextMediaItem(),
                currentIndex = player.currentMediaItemIndex,
                nextIndex = player.nextMediaItemIndex,
                repeatMode = player.repeatMode,
            )
        }

    private enum class FadeOutcome { DONE, ABORT_REWATCH, TRACK_GONE }

    private fun startCrossfadeWatch(videoId: String) {
        crossfadeJob?.cancel()
        if (pendingFadeInForId == videoId) {
            // Crossfade brought us here: keep the near-zero fade
            // factor and any fade-in already running for this track.
            pendingFadeInForId = null
        } else {
            pendingFadeInForId = null
            fadeInJob?.cancel()
            // A new track always starts from the true base volume.
            fadeFactor = 1.0f
            applyOutputVolume()
        }
        crossfadeJob = serviceScope.launch {
            while (true) {
                kotlinx.coroutines.delay(250)
                val seconds =
                    vn.lobie.universemusic.core.SourcePrefs.crossfadeSeconds
                if (seconds !in 5..10) continue
                val snap = playerSnapshot()
                if (snap.mediaId != videoId) return@launch
                // Nothing to crossfade into on the last track, or
                // under repeat-one where the next item is this
                // track itself: let it play out at full volume.
                if (!snap.isPlaying || !snap.hasNext ||
                    !CrossfadeLogic.hasDistinctNext(
                        snap.currentIndex,
                        snap.nextIndex
                    ) ||
                    snap.durationMs <= 0
                ) continue
                val remaining = snap.durationMs - snap.positionMs
                if (remaining in 1..(seconds * 1000L)) {
                    when (runFadeOut(videoId, seconds * 1000L)) {
                        FadeOutcome.DONE,
                        FadeOutcome.TRACK_GONE -> return@launch
                        // Paused, seeked back or crossfade turned
                        // off mid-fade: volume is restored and the
                        // watch stays alive, so resuming or reaching
                        // the end again still fades.
                        FadeOutcome.ABORT_REWATCH -> continue
                    }
                }
            }
        }
    }

    private suspend fun runFadeOut(
        videoId: String,
        windowMs: Long,
    ): FadeOutcome {
        while (true) {
            val seconds =
                vn.lobie.universemusic.core.SourcePrefs.crossfadeSeconds
            val snap = playerSnapshot()
            if (snap.repeatMode == Player.REPEAT_MODE_ONE) {
                fadeFactor = 1.0f
                withContext(Dispatchers.Main) { applyOutputVolume() }
                return FadeOutcome.ABORT_REWATCH
            }
            val remaining = if (snap.durationMs > 0) {
                snap.durationMs - snap.positionMs
            } else {
                Long.MAX_VALUE
            }
            when (
                CrossfadeLogic.decide(
                    expectedId = videoId,
                    currentId = snap.mediaId,
                    isPlaying = snap.isPlaying,
                    crossfadeEnabled = seconds in 5..10,
                    remainingMs = remaining,
                    windowMs = windowMs,
                )
            ) {
                CrossfadeLogic.FadeStep.TRACK_GONE ->
                    // Manual skip or natural end: the new track's
                    // watch owns the volume; never skip again.
                    return FadeOutcome.TRACK_GONE
                CrossfadeLogic.FadeStep.ABORT_REWATCH -> {
                    fadeFactor = 1.0f
                    withContext(Dispatchers.Main) { applyOutputVolume() }
                    return FadeOutcome.ABORT_REWATCH
                }
                CrossfadeLogic.FadeStep.CONTINUE -> {
                    // Volume follows the actual remaining time, so
                    // seeking inside the window stays in sync.
                    fadeFactor =
                        CrossfadeLogic.fadeFactor(remaining, windowMs)
                    withContext(Dispatchers.Main) { applyOutputVolume() }
                    kotlinx.coroutines.delay(100)
                }
                CrossfadeLogic.FadeStep.FINISH -> break
            }
        }
        // Transition + fade-in must complete even though the track
        // change cancels this watch job (startCrossfadeWatch for
        // the next track). The checks inside run on the main
        // thread, atomic against a manual skip from the UI.
        var outcome = FadeOutcome.DONE
        var transitionedTo: String? = null
        withContext(kotlinx.coroutines.NonCancellable) {
            withContext(Dispatchers.Main) {
                when {
                    player.currentMediaItem?.mediaId != videoId ->
                        outcome = FadeOutcome.TRACK_GONE
                    !player.isPlaying -> {
                        fadeFactor = 1.0f
                        applyOutputVolume()
                        outcome = FadeOutcome.ABORT_REWATCH
                    }
                    !CrossfadeLogic.hasDistinctNext(
                        player.currentMediaItemIndex,
                        player.nextMediaItemIndex
                    ) -> {
                        // Last track, or repeat-one switched on
                        // mid-fade: restore full volume and keep
                        // watching instead of fading into silence
                        // or restarting the same track.
                        fadeFactor = 1.0f
                        applyOutputVolume()
                        outcome = FadeOutcome.ABORT_REWATCH
                    }
                    else -> {
                        val nextId = player
                            .getMediaItemAt(player.nextMediaItemIndex)
                            .mediaId
                        pendingFadeInForId = nextId
                        fadeFactor = 0.0f
                        applyOutputVolume()
                        player.seekToNextMediaItem()
                        player.play()
                        transitionedTo = nextId
                    }
                }
            }
            transitionedTo?.let { startFadeIn(it) }
        }
        return outcome
    }

    private fun startFadeIn(videoId: String) {
        fadeInJob?.cancel()
        fadeInJob = serviceScope.launch {
            val steps = 20
            for (i in 0..steps) {
                val stillCurrent = withContext(Dispatchers.Main) {
                    if (player.currentMediaItem?.mediaId == videoId) {
                        fadeFactor = i.toFloat() / steps
                        applyOutputVolume()
                        true
                    } else {
                        false
                    }
                }
                // Skipped away mid-fade-in: the new track's watch
                // owns the volume now.
                if (!stillCurrent) return@launch
                kotlinx.coroutines.delay(100)
            }
            withContext(Dispatchers.Main) {
                if (player.currentMediaItem?.mediaId == videoId) {
                    fadeFactor = 1.0f
                    applyOutputVolume()
                }
            }
        }
    }

    /** SponsorBlock: fetch segments, seek past sponsor/intro parts. */
    private fun startSponsorBlockSkip(videoId: String) {
        sponsorJob?.cancel()
        sponsorJob = serviceScope.launch {
            val body = runCatching {
                val request = okhttp3.Request.Builder()
                    .url(
                        "https://sponsor.ajay.app/api/skipSegments" +
                            "?videoID=$videoId" +
                            "&categories=%5B%22sponsor%22%2C%22intro%22%2C" +
                            "%22outro%22%2C%22selfpromo%22%5D"
                    )
                    .header("User-Agent", "UniverseMusic").build()
                vn.lobie.universemusic.core.UniverseHttpClient.client
                    .newCall(request).execute().use {
                        if (it.isSuccessful) it.body.string() else null
                    }
            }.getOrNull() ?: return@launch
            val segments = Regex(
                """"segment"\s*:\s*\[\s*([0-9.]+)\s*,\s*([0-9.]+)\s*]"""
            ).findAll(body).map {
                SponsorBlockLogic.Segment(
                    startMs = (it.groupValues[1].toDouble() * 1000)
                        .toLong(),
                    endMs = (it.groupValues[2].toDouble() * 1000)
                        .toLong(),
                )
            }.toList()
            val tracker = SponsorBlockLogic.Tracker(segments)
            if (tracker.segments.isEmpty()) return@launch
            LogHelper.printd(
                "SponsorBlock: ${tracker.segments.size} segments"
            )
            // Decisions (pause, deliberate seek into a segment,
            // queue end, source toggled off mid-track) live in
            // SponsorBlockLogic; this loop only polls and seeks.
            // It ends when the track changes or playback ends or
            // goes idle, instead of polling for the rest of the
            // service's life.
            while (true) {
                val snap = playerSnapshot()
                val decision = tracker.decide(
                    expectedId = videoId,
                    currentId = snap.mediaId,
                    endedOrIdle =
                        snap.playbackState == Player.STATE_ENDED ||
                            snap.playbackState == Player.STATE_IDLE,
                    isPlaying = snap.isPlaying,
                    playWhenReady = snap.playWhenReady,
                    enabled = vn.lobie.universemusic.core
                        .SourcePrefs.sourceSponsorBlock,
                    positionMs = snap.positionMs,
                )
                when (decision.action) {
                    SponsorBlockLogic.Action.STOP -> return@launch
                    SponsorBlockLogic.Action.SKIP -> {
                        val seekToMs = decision.seekToMs
                        if (seekToMs != null) {
                            withContext(Dispatchers.Main) {
                                // Re-check on the main thread,
                                // atomic against a manual skip,
                                // pause or seek from the UI.
                                val positionMs =
                                    player.currentPosition
                                when {
                                    player.currentMediaItem
                                        ?.mediaId != videoId -> Unit
                                    !player.isPlaying ->
                                        tracker.onSkipNotApplied()
                                    positionMs >= snap.positionMs -
                                        SponsorBlockLogic
                                            .SEEK_BACK_TOLERANCE_MS &&
                                        positionMs < seekToMs -
                                        SponsorBlockLogic
                                            .END_MARGIN_MS ->
                                        player.seekTo(seekToMs)
                                    // User seeked meanwhile: leave
                                    // it to the next poll, which
                                    // treats landing inside the
                                    // segment as deliberate.
                                    else -> Unit
                                }
                            }
                        }
                    }
                    SponsorBlockLogic.Action.WAIT -> Unit
                }
                kotlinx.coroutines.delay(decision.delayMs)
            }
        }
    }

    private fun showErrorToast(error: PlaybackException) {
        Toast.makeText(applicationContext, error.message, Toast.LENGTH_LONG).show()
    }

    /**
     * Rebuild the current track audio-only at the same position,
     * once per track, instead of leaving the user tapping play
     * into the same malformed-container error.
     */
    /**
     * The user explicitly re-requested video (toggle on or a
     * quality change): forget the audio-only fallback so the
     * rebuilt sources try the video stream again. If it fails
     * again, onPlayerError re-arms the one-time fallback.
     */
    fun clearAudioOnlyFallback() {
        audioFallbackTrackId = null
        mediaSourceFactory.clearAudioOnly()
    }

    private fun fallbackToAudioOnly(trackId: String): Boolean {
        val index = player.currentMediaItemIndex
        val item = player.currentMediaItem ?: return false
        if (index < 0 || index >= player.mediaItemCount) return false
        val position = player.currentPosition.coerceAtLeast(0)
        val wasPlaying = player.playWhenReady
        audioFallbackTrackId = trackId
        mediaSourceFactory.forceAudioOnly(trackId)
        LogHelper.printd(
            "Video stream failed for $trackId, " +
                "falling back to audio-only at ${position}ms"
        )
        player.replaceMediaItem(index, item)
        player.seekTo(index, position)
        player.prepare()
        if (wasPlaying) player.play()
        Toast.makeText(
            applicationContext,
            getString(R.string.video_fallback_audio_only),
            Toast.LENGTH_SHORT
        ).show()
        return true
    }

    /**
     * HTTP error status on the stream (expired signed URL, dead
     * proxy): drop the cached formats so reopening re-resolves
     * through the source chain, and resume at the same position.
     * Once per failure; if the fresh URL also fails, recovery
     * moves on to skip/stop instead of looping.
     */
    private fun retryWithFreshStream(trackId: String): Boolean {
        val index = player.currentMediaItemIndex
        val item = player.currentMediaItem ?: return false
        if (index < 0 || index >= player.mediaItemCount) return false
        val position = player.currentPosition.coerceAtLeast(0)
        val wasPlaying = player.playWhenReady
        freshStreamRetryTrackId = trackId
        freshStreamRetryPositionMs = position
        mediaSourceFactory.invalidateFormats(trackId)
        LogHelper.printd(
            "Stream HTTP error for $trackId, " +
                "re-resolving fresh stream at ${position}ms"
        )
        player.replaceMediaItem(index, item)
        player.seekTo(index, position)
        player.prepare()
        if (wasPlaying) player.play()
        watchFreshStreamRetry(trackId)
        return true
    }

    /**
     * Poll until the fresh-stream retry flag may clear. The old
     * one-shot check 30s after READY missed every case where the
     * user paused inside that window, the retry landed near the
     * end of the track, or playback only stabilised later — the
     * flag then stuck for the whole session and replaying the
     * song skipped on its first HTTP error instead of retrying.
     * Polling while paused is cheap and resumes clearing as soon
     * as playback does. After 10 minutes the flag clears anyway:
     * a fresh URL that was going to fail does so within seconds,
     * and a track paused that long may well have an expired URL
     * again on resume, which deserves its own retry.
     */
    private fun watchFreshStreamRetry(trackId: String) {
        freshStreamRetryJob?.cancel()
        freshStreamRetryJob = serviceScope.launch {
            var polls = 0
            while (true) {
                kotlinx.coroutines.delay(2_000)
                polls++
                val cleared = withContext(Dispatchers.Main) {
                    if (freshStreamRetryTrackId != trackId) {
                        // Cleared on track change, or a newer retry
                        // replaced this watcher.
                        true
                    } else if (
                        PlaybackRecovery.shouldClearFreshStreamRetry(
                            retryTrackId = trackId,
                            currentTrackId =
                                player.currentMediaItem?.mediaId,
                            positionMs = player.currentPosition,
                            retryPositionMs =
                                freshStreamRetryPositionMs,
                            durationMs = player.duration,
                        )
                    ) {
                        freshStreamRetryTrackId = null
                        true
                    } else if (polls >= 300) {
                        freshStreamRetryTrackId = null
                        true
                    } else {
                        false
                    }
                }
                if (cleared) break
            }
        }
    }

    private fun skipAfterError() {
        val index = player.currentMediaItemIndex
        val count = player.mediaItemCount
        val nextIndex = when {
            index + 1 < count -> index + 1
            player.repeatMode == Player.REPEAT_MODE_ALL && count > 1 -> 0
            else -> -1
        }
        if (nextIndex < 0) {
            stopAfterError()
            return
        }
        consecutiveRecoverySkips++
        LogHelper.printd(
            "Skipping track after playback error " +
                "($consecutiveRecoverySkips/${PlaybackRecovery.MAX_CONSECUTIVE_SKIPS})"
        )
        val wasPlaying = player.playWhenReady
        player.seekTo(nextIndex, C.TIME_UNSET)
        player.prepare()
        if (wasPlaying) player.play()
        Toast.makeText(
            applicationContext,
            getString(R.string.song_unavailable_message),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun stopAfterError() {
        LogHelper.printd("Stopping playback after repeated playback errors")
        player.pause()
        Toast.makeText(
            applicationContext,
            getString(R.string.song_unavailable_message),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun skipToNextAvailableItem() {
        Toast.makeText(
            applicationContext,
            getString(R.string.song_unavailable_message), Toast.LENGTH_SHORT
        ).show()

        val itemCount = player.mediaItemCount
        if (itemCount == 0) {
            return
        }

        val startIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val wrapAround = player.repeatMode == Player.REPEAT_MODE_ALL
        var index = startIndex

        repeat(itemCount) {
            index += 1
            if (index >= itemCount) {
                if (!wrapAround) {
                    player.stop()
                    return
                }
                index = 0
            }

            if (player.getMediaItemAt(index).isAvailable) {
                player.seekTo(index, C.TIME_UNSET)
                player.prepare()
                return
            }

        }

        player.stop()
    }

    private fun updateCurrentMediaItemThumbnail(mediaItem: MediaItem?) {
        if (mediaItem == null) {
            return
        }

        val context = applicationContext
        val songId = mediaItem.mediaId

        serviceScope.launch {
            try {
                val imageDir = UniverseHelper.getDownloadDirectory(
                    context,
                    Constants.Downloads.THUMBNAILS_FOLDER
                )

                val downloadedImage = File(imageDir, "$songId.jpg")
                if (downloadedImage.exists()) {
                    val imageBytes = downloadedImage.readBytes()

                    updateMediaItemArtwork(
                        mediaItem,
                        imageBytes.cappedTo(),
                        downloadedImage.toUri()
                    )
                    return@launch
                }

                songRepository.getSongInfo(songId)
                    .collect { result ->
                        when (result) {
                            is ApiResult.Success -> {
                                val song = result.data
                                val thumbnail = song.thumbnailHref
                                if (thumbnail.isNotBlank()) {
                                    val artBytes = UniverseHelper.fetchArtworkBytes(thumbnail)
                                    if (artBytes != null) {
                                        updateMediaItemArtwork(
                                            mediaItem,
                                            artBytes,
                                            song.thumbnailHref.toUri()
                                        )
                                    }
                                    return@collect
                                }
                            }

                            is ApiResult.Error -> {
                                error("Request to YouTube failed")
                            }

                            else -> {}
                        }
                    }
            } catch (ex: Exception) {
                printe(
                    message = "Failed to get full res thumbnail for $songId. Error : ${ex.message}",
                )
            }
        }
    }

    private suspend fun updateMediaItemArtwork(
        mediaItem: MediaItem,
        artBytes: ByteArray?,
        uri: Uri
    ) {
        val extras = mediaItem.mediaMetadata.extras
        extras?.putString(
            Constants.ExoPlayer.SongMetadata.UID,
            Uuid.random().toString()
        )

        val updated = mediaItem.buildUpon()
            .setMediaMetadata(
                mediaItem.mediaMetadata.buildUpon()
                    .setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .setArtworkUri(uri)
                    .setExtras(extras)
                    .build()
            )
            .build()

        withContext(Dispatchers.Main) {
            if (player.currentMediaItem?.mediaId == mediaItem.mediaId) {
                player.replaceMediaItem(
                    player.currentMediaItemIndex,
                    updated
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
private class AlwaysAvailableSkipCommandsPlayer(player: Player) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands {
        return super.getAvailableCommands().buildUpon()
            .add(COMMAND_SEEK_TO_NEXT)
            .add(COMMAND_SEEK_TO_PREVIOUS)
            .build()
    }
}