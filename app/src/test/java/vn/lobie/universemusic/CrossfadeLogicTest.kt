package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.lobie.universemusic.audio.CrossfadeLogic
import vn.lobie.universemusic.audio.CrossfadeLogic.FadeStep

class CrossfadeLogicTest {

    private val window = 7_000L

    private fun decide(
        currentId: String? = "song-a",
        isPlaying: Boolean = true,
        enabled: Boolean = true,
        remainingMs: Long = 3_000L,
    ) = CrossfadeLogic.decide(
        expectedId = "song-a",
        currentId = currentId,
        isPlaying = isPlaying,
        crossfadeEnabled = enabled,
        remainingMs = remainingMs,
        windowMs = window,
    )

    @Test
    fun `manual skip during fade-out leaves the new track alone`() {
        assertEquals(FadeStep.TRACK_GONE, decide(currentId = "song-b"))
        assertEquals(FadeStep.TRACK_GONE, decide(currentId = null))
    }

    @Test
    fun `seek back out of the window aborts and rewatches`() {
        assertEquals(
            FadeStep.ABORT_REWATCH,
            decide(remainingMs = window + 5_000L),
        )
        // Small jitter past the window edge still continues.
        assertEquals(
            FadeStep.CONTINUE,
            decide(remainingMs = window + 500L),
        )
    }

    @Test
    fun `pause buffering or disabling crossfade aborts and rewatches`() {
        assertEquals(FadeStep.ABORT_REWATCH, decide(isPlaying = false))
        assertEquals(FadeStep.ABORT_REWATCH, decide(enabled = false))
    }

    @Test
    fun `near the end finishes, mid-window continues`() {
        assertEquals(FadeStep.FINISH, decide(remainingMs = 150L))
        assertEquals(FadeStep.FINISH, decide(remainingMs = 0L))
        assertEquals(FadeStep.CONTINUE, decide(remainingMs = 3_000L))
    }

    @Test
    fun `fade factor follows remaining time and clamps`() {
        assertEquals(1f, CrossfadeLogic.fadeFactor(window, window))
        assertEquals(0.5f, CrossfadeLogic.fadeFactor(3_500L, window))
        assertEquals(0f, CrossfadeLogic.fadeFactor(0L, window))
        // Seeked back: never above full volume.
        assertEquals(1f, CrossfadeLogic.fadeFactor(60_000L, window))
        assertEquals(1f, CrossfadeLogic.fadeFactor(3_000L, 0L))
    }
}
