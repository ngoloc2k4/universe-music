package vn.lobie.universemusic.audio

/**
 * Pure decisions for the SponsorBlock skip watcher, kept separate
 * from PlaybackService so the awkward cases (pause, deliberate
 * seek into a segment, queue end, toggling the source off
 * mid-track) are unit-testable.
 *
 * A segment is skipped only while actually playing. If the user
 * deliberately seeks into a segment (backwards, or a large jump
 * forwards), that segment is left alone until playback leaves it:
 * seeking back to hear the sponsor/intro must not bounce straight
 * past it again. Playing into a segment naturally, or seeking to
 * before it and playing through, still skips.
 */
object SponsorBlockLogic {

    data class Segment(val startMs: Long, val endMs: Long)

    enum class Action { SKIP, WAIT, STOP }

    data class Decision(
        val action: Action,
        val seekToMs: Long? = null,
        val delayMs: Long = POLL_PLAYING_MS,
    )

    /** Poll cadence while playing (or buffering to play). */
    const val POLL_PLAYING_MS = 500L

    /** Poll cadence while paused or disabled: nothing can be
     * skipped, only a resume, a seek or a toggle matters. */
    const val POLL_IDLE_MS = 2_000L

    /** Do not bother skipping the last sliver of a segment. */
    const val END_MARGIN_MS = 500L

    /** Position moving backwards by more than this is a seek,
     * not jitter. */
    const val SEEK_BACK_TOLERANCE_MS = 1_500L

    /** Position jumping forwards by more than this between polls
     * is a seek, not playback (even at the fastest speed). */
    const val SEEK_FORWARD_TOLERANCE_MS = 3_000L

    /** Sort, drop invalid segments and merge overlapping ones so
     * one skip never lands inside the next segment. */
    fun normalize(segments: List<Segment>): List<Segment> {
        val sorted = segments
            .filter { it.startMs >= 0 && it.endMs > it.startMs }
            .sortedBy { it.startMs }
        val merged = mutableListOf<Segment>()
        for (segment in sorted) {
            val last = merged.lastOrNull()
            if (last != null && segment.startMs <= last.endMs) {
                if (segment.endMs > last.endMs) {
                    merged[merged.lastIndex] =
                        last.copy(endMs = segment.endMs)
                }
            } else {
                merged += segment
            }
        }
        return merged
    }

    class Tracker(segments: List<Segment>) {
        val segments: List<Segment> = normalize(segments)

        private var lastPositionMs: Long? = null

        /** Segment the user deliberately seeked into; left alone
         * until playback leaves it. */
        private var suppressed: Segment? = null

        /**
         * The service decided to skip but could not seek (the
         * user paused in between). Forget the expected seek
         * target so the segment is not mistaken for one the user
         * deliberately seeked back into; it skips on resume.
         */
        fun onSkipNotApplied() {
            lastPositionMs = null
            suppressed = null
        }

        fun decide(
            expectedId: String,
            currentId: String?,
            endedOrIdle: Boolean,
            isPlaying: Boolean,
            playWhenReady: Boolean,
            enabled: Boolean,
            positionMs: Long,
        ): Decision {
            // Queue ended, player went idle or another track is
            // current: the watcher is done, not polling forever.
            if (currentId != expectedId || endedOrIdle) {
                return Decision(Action.STOP)
            }
            if (!enabled) {
                // Turned off mid-track: never skip. Reset so
                // turning it back on starts from a clean slate
                // instead of mistaking the elapsed position for
                // a deliberate seek.
                lastPositionMs = null
                suppressed = null
                return Decision(Action.WAIT, delayMs = POLL_IDLE_MS)
            }

            suppressed?.let {
                if (positionMs < it.startMs ||
                    positionMs >= it.endMs
                ) {
                    suppressed = null
                }
            }

            val previous = lastPositionMs
            if (previous != null &&
                (positionMs < previous - SEEK_BACK_TOLERANCE_MS ||
                    positionMs > previous + SEEK_FORWARD_TOLERANCE_MS)
            ) {
                // Deliberate seek: if it landed inside a segment,
                // the user wants to hear it.
                suppressed = segments.firstOrNull {
                    positionMs >= it.startMs && positionMs < it.endMs
                }
            }
            lastPositionMs = positionMs

            // Never seek while paused or buffering. A segment the
            // track is sitting in gets skipped once playback
            // actually resumes, unless the user seeked into it.
            if (!isPlaying) {
                return Decision(
                    Action.WAIT,
                    delayMs = if (playWhenReady) {
                        POLL_PLAYING_MS
                    } else {
                        POLL_IDLE_MS
                    },
                )
            }

            val hit = segments.firstOrNull {
                it != suppressed &&
                    positionMs >= it.startMs &&
                    positionMs < it.endMs - END_MARGIN_MS
            } ?: return Decision(Action.WAIT)

            // Expect the next position at the seek target, so our
            // own skip is not mistaken for a deliberate seek into
            // whatever follows.
            lastPositionMs = hit.endMs
            return Decision(Action.SKIP, seekToMs = hit.endMs)
        }
    }
}
