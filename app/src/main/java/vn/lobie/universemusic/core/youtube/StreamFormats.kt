package vn.lobie.universemusic.core.youtube

/**
 * The audio stream resolved for one song. Playback is audio-only
 * (video viewing was removed), so extractors no longer parse or
 * carry video renditions nobody plays.
 */
data class StreamFormats(
    val audioUrl: String,
    val audioMimeType: String = "",
) {
    companion object {
        /**
         * Cache keys must identify the exact encoding, not just the
         * song: sharing one key across encodings made the cache
         * serve bytes from one encoding at offsets of another,
         * which the extractor rejected as a malformed container.
         * The "-audio-" segment is kept so audio cached by older
         * builds stays valid.
         */
        fun audioCacheKey(youtubeId: String, audioMimeType: String): String =
            "$youtubeId-audio-${codecFamily(audioMimeType)}"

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
         * "audio/mp4; codecs=\"mp4a.40.2\"" -> "mp4a",
         * "audio/webm; codecs=\"opus\"" -> "opus",
         * "audio/mp4" -> "mp4", blank -> "unknown".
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
