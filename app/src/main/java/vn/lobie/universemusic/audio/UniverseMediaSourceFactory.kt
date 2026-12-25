package vn.lobie.universemusic.audio

import android.app.Application
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.core.helpers.LogHelper
import vn.lobie.universemusic.core.managers.PlayerManager
import vn.lobie.universemusic.core.youtube.StreamFormats
import vn.lobie.universemusic.core.youtube.YoutubeDataExtractor
import vn.lobie.universemusic.models.Song
import vn.lobie.universemusic.models.enums.VideoQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Builds one merged source per song: best audio plus the single
 * video rendition matching the selected quality (Auto caps at
 * 360p). Whether the video stream is part of the source is
 * decided here, at creation time, for every queued item, so
 * toggling video mode or quality rebuilds the queue's sources
 * at the same position (PlayerManager.rebuildQueueSources).
 *
 * Stream URLs are resolved lazily by [ResolvingDataSource] when a
 * source actually opens on a loader thread. Resolving eagerly in
 * createMediaSource blocked the calling thread on network for
 * every queued item: the player froze for seconds on open, audio
 * eventually started, then the process died.
 */
@OptIn(UnstableApi::class)
class UniverseMediaSourceFactory(
    private val application: Application,
    cacheDataSourceFactory: DataSource.Factory,
) : MediaSource.Factory {

    private class CachedFormats(
        val formats: StreamFormats,
        val resolvedAtMs: Long,
    )

    private val formatsCache = ConcurrentHashMap<String, CachedFormats>()

    /**
     * Drop the cached formats for one song so the next open
     * re-resolves through the source chain. Used when playback
     * hits an HTTP error status: the signed URL has expired or
     * the proxy that issued it is gone, and reopening the same
     * URL would fail identically.
     */
    fun invalidateFormats(youtubeId: String) {
        formatsCache.remove(youtubeId)
    }

    /**
     * Track forced to audio-only after a container/decoder error in
     * video mode. Per track, so the next song still gets video and
     * the user's video toggle is left untouched.
     */
    @Volatile
    private var audioOnlyVideoId: String? = null

    fun forceAudioOnly(youtubeId: String) {
        audioOnlyVideoId = youtubeId
    }

    /**
     * Forget the forced audio-only track. Without this the flag
     * lived for the whole process: a song whose video stream
     * failed once stayed audio-only on every later replay, even
     * after other tracks played fine and the user toggled video
     * off and back on. Cleared when playback moves to a
     * different track and when the user explicitly re-requests
     * video (toggle on / quality change), so the next source
     * creation for that song tries video again; if it fails
     * again, the one-time fallback re-arms the same way.
     */
    fun clearAudioOnly() {
        audioOnlyVideoId = null
    }

    private val loggedCacheKeys = ConcurrentHashMap<String, String>()

    private val resolvingFactory = ResolvingDataSource.Factory(
        cacheDataSourceFactory
    ) { dataSpec -> resolve(dataSpec) }

    private val progressiveFactory = ProgressiveMediaSource.Factory(resolvingFactory)
    private val defaultFactory = DefaultMediaSourceFactory(cacheDataSourceFactory)

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: androidx.media3.exoplayer.drm.DrmSessionManagerProvider
    ): MediaSource.Factory = this

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
    ): MediaSource.Factory = this

    override fun getSupportedTypes(): IntArray = defaultFactory.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri?.toString().orEmpty()
        if (!uri.startsWith(Constants.YoutubeApi.YOUTUBE_URL_PREFIX)) {
            return defaultFactory.createMediaSource(mediaItem)
        }
        val song = Song.createFromYoutubeUrl(uri)

        fun source(kind: String): MediaSource {
            // Child items must carry the song metadata: ExoPlayer
            // reports the merged source's first child as the
            // current item, so blank children blanked the player,
            // queue, mini player and lock screen.
            val item = MediaItem.Builder()
                .setUri(uri)
                .setMediaId(mediaItem.mediaId)
                .setMediaMetadata(mediaItem.mediaMetadata)
                .setCustomCacheKey("${song.youtubeId}-$kind")
                .build()
            return progressiveFactory.createMediaSource(item)
        }

        // Music-only: do not even open the video stream.
        // Toggling video on rebuilds the current source. A track
        // that already failed in video mode stays audio-only.
        return if (PlayerManager.videoMode.value &&
            song.youtubeId != audioOnlyVideoId
        ) {
            MergingMediaSource(source("audio"), source("video"))
        } else {
            source("audio")
        }
    }

    /**
     * Runs on a loader thread when playback actually opens the
     * source. The cache key says which stream is wanted; resolved
     * formats are cached per song so audio and video share one
     * player-info request.
     */
    private fun resolve(dataSpec: DataSpec): DataSpec {
        val cacheKey = dataSpec.key.orEmpty()
        val videoId = cacheKey.substringBeforeLast('-')
        val kind = cacheKey.substringAfterLast('-')
        if (videoId.isBlank() || (kind != "audio" && kind != "video")) {
            return dataSpec
        }
        val nowMs = System.currentTimeMillis()
        val cached = formatsCache[videoId]?.takeIf {
            StreamFormats.isStreamCacheFresh(
                it.formats.audioUrl, it.resolvedAtMs, nowMs
            )
        }
        val formats = cached?.formats ?: runBlocking(Dispatchers.IO) {
            LogHelper.printd("Resolving streams for $videoId ($kind)")
            YoutubeDataExtractor.getSongStreams(
                application,
                Song(youtubeId = videoId)
            )
        }.also {
            formatsCache[videoId] = CachedFormats(it, nowMs)
        }

        // The cache key set here must name the exact encoding:
        // the child item's key only says audio/video, and sharing
        // it across renditions poisoned the cache after a quality
        // or codec switch (malformed container on the next play).
        // Entries under the old shared key are simply orphaned.
        val rendition = if (kind == "audio" || formats.videos.isEmpty()) {
            null
        } else {
            val quality = PlayerManager.videoQuality.value
            val maxHeight = if (quality == VideoQuality.AUTO) 360 else quality.maxHeight
            formats.videos
                .filter { it.height <= maxHeight }
                .maxByOrNull { it.height }
                ?: formats.videos.minByOrNull { it.height }
        }
        val url = rendition?.url ?: formats.audioUrl
        val formatCacheKey = if (rendition != null) {
            StreamFormats.videoCacheKey(videoId, rendition)
        } else {
            StreamFormats.audioCacheKey(videoId, formats.audioMimeType)
        }
        if (loggedCacheKeys.put(cacheKey, formatCacheKey) != formatCacheKey) {
            LogHelper.printd("Stream cache key: $formatCacheKey")
        }
        val resolvedUri = if (url.startsWith("/")) {
            android.net.Uri.fromFile(File(url))
        } else {
            url.toUri()
        }
        return dataSpec.buildUpon()
            .setUri(resolvedUri)
            .setKey(formatCacheKey)
            .build()
    }
}
