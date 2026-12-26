package vn.lobie.universemusic.audio

/**
 * Pure decisions for the crossfade fade-out, kept separate from
 * PlaybackService so the awkward cases (manual skip/seek, pause,
 * buffering, disabling crossfade mid-fade) are unit-testable.
 */
object CrossfadeLogic {

    enum class FadeStep {
        /** Keep fading; volume follows the remaining time. */
        CONTINUE,

        /** Close enough to the end: move to the next track now. */
        FINISH,

        /**
         * Stop this fade, restore full volume and keep watching:
         * the user paused, playback is buffering, crossfade was
         * turned off, or they seeked back out of the fade window.
         * The fade may legitimately trigger again later.
         */
        ABORT_REWATCH,

        /**
         * A different track is current (manual skip or natural
         * end). The new track's watch owns the volume now, so the
         * old fade must not touch it or skip another track.
         */
        TRACK_GONE,
    }

    /** Seek-back slack so normal position jitter does not abort. */
    const val SEEK_BACK_TOLERANCE_MS = 1_500L

    /** At or below this much remaining time, transition. */
    const val FINISH_THRESHOLD_MS = 200L

    /**
     * Whether crossfade has a different track to move into.
     * hasNextMediaItem() is also true under repeat-one (and for a
     * one-item queue under repeat-all), where the "next" item is
     * the current one: fading out and seeking to it restarted the
     * same song every loop, cutting its outro. Repeat-one must
     * play the track out in full.
     */
    fun hasDistinctNext(currentIndex: Int, nextIndex: Int): Boolean =
        nextIndex >= 0 && nextIndex != currentIndex

    /**
     * Fade factor derived from the actual remaining time, so a
     * seek forward inside the window drops the volume to match
     * instead of dragging the old schedule over the next track.
     */
    fun fadeFactor(remainingMs: Long, windowMs: Long): Float {
        if (windowMs <= 0L) return 1f
        return (remainingMs.toFloat() / windowMs.toFloat())
            .coerceIn(0f, 1f)
    }

    fun decide(
        expectedId: String,
        currentId: String?,
        isPlaying: Boolean,
        crossfadeEnabled: Boolean,
        remainingMs: Long,
        windowMs: Long,
    ): FadeStep = when {
        currentId != expectedId -> FadeStep.TRACK_GONE
        !crossfadeEnabled || !isPlaying -> FadeStep.ABORT_REWATCH
        remainingMs > windowMs + SEEK_BACK_TOLERANCE_MS ->
            FadeStep.ABORT_REWATCH
        remainingMs <= FINISH_THRESHOLD_MS -> FadeStep.FINISH
        else -> FadeStep.CONTINUE
    }
}
