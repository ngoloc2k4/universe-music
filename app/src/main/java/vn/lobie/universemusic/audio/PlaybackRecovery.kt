package vn.lobie.universemusic.audio

import androidx.media3.common.PlaybackException

/**
 * Decision logic for container/decoder playback errors (for
 * example ERROR_CODE_PARSING_CONTAINER_MALFORMED, "Invalid NAL
 * length"). Without recovery the player just toasts and every tap
 * on play repeats the same error on the same bytes.
 *
 * Order: in video mode, drop this track to audio-only once; if it
 * still fails (or video was already off), skip to the next track,
 * capped so a queue of broken items cannot skip forever; then stop.
 *
 * An HTTP error status (typically 403) usually means the signed
 * stream URL expired while the track sat in the queue or paused:
 * drop the cached formats and re-resolve a fresh URL once at the
 * same position before giving up on the track. Plain network
 * failures keep the existing handling — re-resolving cannot help
 * while offline and skipping would burn through the queue.
 * Other error kinds return null and keep the existing handling.
 */
object PlaybackRecovery {

    enum class Action {
        FALLBACK_AUDIO_ONLY, RETRY_FRESH_STREAM, SKIP_TRACK, STOP
    }

    const val MAX_CONSECUTIVE_SKIPS = 3

    private val containerErrorCodes = setOf(
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    )

    fun decide(
        errorCode: Int,
        videoMode: Boolean,
        alreadyFellBack: Boolean,
        consecutiveSkips: Int,
        alreadyRetriedFreshStream: Boolean = false,
    ): Action? {
        if (errorCode ==
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        ) {
            if (!alreadyRetriedFreshStream) {
                return Action.RETRY_FRESH_STREAM
            }
            if (consecutiveSkips < MAX_CONSECUTIVE_SKIPS) {
                return Action.SKIP_TRACK
            }
            return Action.STOP
        }
        if (errorCode !in containerErrorCodes) return null
        if (videoMode && !alreadyFellBack) return Action.FALLBACK_AUDIO_ONLY
        if (consecutiveSkips < MAX_CONSECUTIVE_SKIPS) return Action.SKIP_TRACK
        return Action.STOP
    }
}
