package vn.lobie.universemusic.core.youtube

data class VideoRendition(
    val height: Int,
    val width: Int,
    val bitrate: Int,
    val mimeType: String,
    val url: String,
)

/**
 * Audio plus every video rendition from one player response. The
 * media source merges them, so switching between music-only and
 * video is a track-selection change on the same timeline: no seek,
 * no re-resolve, no restart of the audio.
 */
data class StreamFormats(
    val audioUrl: String,
    val videos: List<VideoRendition>,
    val audioMimeType: String = "",
) {
    companion object {
        /**
         * One rendition per height, capped at 1080p, preferring
         * AVC (mp4) for decoder compatibility, then bitrate.
         */
        fun selectRenditions(all: List<VideoRendition>): List<VideoRendition> =
            all.filter { it.height in 144..1080 && it.url.isNotBlank() }
                .groupBy { it.height }
                .values
                .map { group ->
                    group.maxWithOrNull(
                        compareBy<VideoRendition> { it.mimeType.contains("avc") }
                            .thenBy { it.bitrate }
                    )!!
                }
                .sortedBy { it.height }

        /**
         * Cache keys must identify the exact encoding, not just the
         * song. Sharing one key across renditions made the cache
         * serve bytes from one encoding at offsets of another after
         * a quality/codec switch, which the extractor rejected as a
         * malformed container ("Invalid NAL length").
         */
        fun audioCacheKey(youtubeId: String, audioMimeType: String): String =
            "$youtubeId-audio-${codecFamily(audioMimeType)}"

        fun videoCacheKey(youtubeId: String, rendition: VideoRendition): String =
            "$youtubeId-video-${rendition.height}" +
                "-${codecFamily(rendition.mimeType)}-${rendition.bitrate}"

        /** Refresh this long before a signed URL actually expires. */
        const val EXPIRY_SAFETY_MS = 5 * 60 * 1000L

        /** Lifetime assumed when the URL carries no expiry. */
        const val DEFAULT_TTL_MS = 2 * 60 * 60 * 1000L

        /**
         * Signed YouTube stream URLs carry `expire=<epoch seconds>`
         * and stop working (HTTP 403) after it. The formats cache
         * used to keep them for the whole process lifetime, so a
         * track queued or paused for hours, or replayed later in
         * the same session, opened a dead URL and just toasted.
         * Local files never expire; URLs without an expiry (Piped /
         * Invidious proxies) get a conservative TTL instead.
         */
        fun isStreamCacheFresh(
            audioUrl: String,
            resolvedAtMs: Long,
            nowMs: Long,
        ): Boolean {
            if (audioUrl.startsWith("/")) return true
            val expireSeconds = Regex("[?&]expire=(\\d+)")
                .find(audioUrl)?.groupValues?.get(1)?.toLongOrNull()
            return if (expireSeconds != null) {
                nowMs < expireSeconds * 1000 - EXPIRY_SAFETY_MS
            } else {
                nowMs - resolvedAtMs < DEFAULT_TTL_MS
            }
        }

        /**
         * "video/mp4; codecs=\"avc1.640028\"" -> "avc1",
         * "audio/webm; codecs=\"opus\"" -> "opus",
         * "video/mp4" -> "mp4", blank -> "unknown".
         */
        fun codecFamily(mimeType: String): String {
            val codecs = mimeType.substringAfter("codecs=", "")
                .trim().trim('"', '\'')
            val raw = if (codecs.isNotEmpty()) {
                codecs.substringBefore(',').substringBefore('.')
            } else {
                mimeType.substringBefore(';').substringAfter('/', "")
            }
            val sanitised = raw.lowercase().filter { it.isLetterOrDigit() }
            return sanitised.ifEmpty { "unknown" }
        }
    }
}
