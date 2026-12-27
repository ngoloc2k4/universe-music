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
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.core.helpers.LogHelper
import vn.lobie.universemusic.core.youtube.StreamFormats
import vn.lobie.universemusic.core.youtube.YoutubeDataExtractor
import vn.lobie.universemusic.models.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Builds one audio source per song: video viewing was removed
 * (audio-only for smooth playback), so no video stream is ever
 * opened.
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

        // Child item must carry the song metadata: ExoPlayer
        // reports the source's item as the current item, so a
        // blank child blanked the player, queue, mini player
        // and lock screen. The "-audio" cache-key suffix is
        // what resolve() keys on; keep it stable so cached
        // audio from earlier builds stays valid.
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(mediaItem.mediaId)
            .setMediaMetadata(mediaItem.mediaMetadata)
            .setCustomCacheKey("${song.youtubeId}-audio")
            .build()
        return progressiveFactory.createMediaSource(item)
    }

    /**
     * Runs on a loader thread when playback actually opens the
     * source. Resolved formats are cached per song so reopening
     * a track does not repeat the player-info request.
     */
    private fun resolve(dataSpec: DataSpec): DataSpec {
        val cacheKey = dataSpec.key.orEmpty()
        val videoId = cacheKey.substringBeforeLast('-')
        val kind = cacheKey.substringAfterLast('-')
        if (videoId.isBlank() || kind != "audio") {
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
        // the child item's key only says audio, and sharing it
        // across codecs poisoned the cache after a codec switch
        // (malformed container on the next play).
        val url = formats.audioUrl
        val formatCacheKey =
            StreamFormats.audioCacheKey(videoId, formats.audioMimeType)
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
