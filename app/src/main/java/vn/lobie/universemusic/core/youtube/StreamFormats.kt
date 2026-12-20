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
