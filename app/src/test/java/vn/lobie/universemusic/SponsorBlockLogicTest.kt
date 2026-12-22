package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.lobie.universemusic.audio.SponsorBlockLogic
import vn.lobie.universemusic.audio.SponsorBlockLogic.Action
import vn.lobie.universemusic.audio.SponsorBlockLogic.Segment

class SponsorBlockLogicTest {

    private val intro = Segment(0L, 10_000L)
    private val sponsor = Segment(60_000L, 90_000L)

    private fun tracker() =
        SponsorBlockLogic.Tracker(listOf(intro, sponsor))

    private fun SponsorBlockLogic.Tracker.decide(
        positionMs: Long,
        currentId: String? = "song-a",
        endedOrIdle: Boolean = false,
        isPlaying: Boolean = true,
        playWhenReady: Boolean = true,
        enabled: Boolean = true,
    ) = decide(
        expectedId = "song-a",
        currentId = currentId,
        endedOrIdle = endedOrIdle,
        isPlaying = isPlaying,
        playWhenReady = playWhenReady,
        enabled = enabled,
        positionMs = positionMs,
    )

    @Test
    fun `segments are sorted filtered and merged`() {
        assertEquals(
            listOf(Segment(0L, 15_000L), Segment(60_000L, 90_000L)),
            SponsorBlockLogic.normalize(
                listOf(
                    sponsor,
                    Segment(5_000L, 15_000L),
                    intro,
                    Segment(20_000L, 20_000L),
                    Segment(-1L, 5_000L),
                ),
            ),
        )
    }

    @Test
    fun `playing into a segment skips to its end`() {
        val tracker = tracker()
        assertEquals(Action.WAIT, tracker.decide(59_500L).action)
        val decision = tracker.decide(60_100L)
        assertEquals(Action.SKIP, decision.action)
        assertEquals(90_000L, decision.seekToMs)
        // Our own skip is not a deliberate seek: the next segment
        // reached naturally still skips.
        assertEquals(Action.WAIT, tracker.decide(90_400L).action)
    }

    @Test
    fun `intro at track start skips once playing`() {
        val tracker = tracker()
        // Buffering at 0: wait, do not seek yet.
        val buffering = tracker.decide(0L, isPlaying = false)
        assertEquals(Action.WAIT, buffering.action)
        assertEquals(
            SponsorBlockLogic.POLL_PLAYING_MS,
            buffering.delayMs,
        )
        assertEquals(Action.SKIP, tracker.decide(200L).action)
    }

    @Test
    fun `paused inside a segment does not seek until resume`() {
        val tracker = tracker()
        tracker.decide(59_500L)
        val paused = tracker.decide(
            60_100L,
            isPlaying = false,
            playWhenReady = false,
        )
        assertEquals(Action.WAIT, paused.action)
        assertNull(paused.seekToMs)
        assertEquals(SponsorBlockLogic.POLL_IDLE_MS, paused.delayMs)
        // Still paused at the same spot: still no seek.
        assertEquals(
            Action.WAIT,
            tracker.decide(
                60_100L,
                isPlaying = false,
                playWhenReady = false,
            ).action,
        )
        assertEquals(Action.SKIP, tracker.decide(60_300L).action)
    }

    @Test
    fun `seeking back into a segment leaves it alone`() {
        val tracker = tracker()
        tracker.decide(100_000L)
        // Deliberate seek back into the sponsor.
        assertEquals(Action.WAIT, tracker.decide(65_000L).action)
        assertEquals(Action.WAIT, tracker.decide(70_000L).action)
        assertEquals(Action.WAIT, tracker.decide(89_000L).action)
        // After leaving it, seeking before it and playing through
        // skips again.
        assertEquals(Action.WAIT, tracker.decide(95_000L).action)
        assertEquals(Action.WAIT, tracker.decide(59_000L).action)
        assertEquals(Action.SKIP, tracker.decide(60_100L).action)
    }

    @Test
    fun `seeking into a segment while paused leaves it alone`() {
        val tracker = tracker()
        tracker.decide(100_000L)
        assertEquals(
            Action.WAIT,
            tracker.decide(
                65_000L,
                isPlaying = false,
                playWhenReady = false,
            ).action,
        )
        // Resuming inside it must not bounce past it.
        assertEquals(Action.WAIT, tracker.decide(65_400L).action)
        assertEquals(Action.WAIT, tracker.decide(80_000L).action)
    }

    @Test
    fun `large jump forward into a segment leaves it alone`() {
        val tracker = tracker()
        tracker.decide(30_000L)
        assertEquals(Action.WAIT, tracker.decide(65_000L).action)
        assertEquals(Action.WAIT, tracker.decide(66_000L).action)
    }

    @Test
    fun `queue end idle or another track stops the watcher`() {
        assertEquals(
            Action.STOP,
            tracker().decide(0L, endedOrIdle = true).action,
        )
        assertEquals(
            Action.STOP,
            tracker().decide(0L, currentId = "song-b").action,
        )
        assertEquals(
            Action.STOP,
            tracker().decide(0L, currentId = null).action,
        )
    }

    @Test
    fun `disabling mid-track stops skips re-enabling resumes`() {
        val tracker = tracker()
        tracker.decide(59_500L)
        val off = tracker.decide(60_100L, enabled = false)
        assertEquals(Action.WAIT, off.action)
        assertEquals(SponsorBlockLogic.POLL_IDLE_MS, off.delayMs)
        assertEquals(
            Action.WAIT,
            tracker.decide(70_000L, enabled = false).action,
        )
        // Back on while still inside: skip, the elapsed position
        // is not mistaken for a deliberate seek.
        assertEquals(Action.SKIP, tracker.decide(70_500L).action)
    }

    @Test
    fun `skip blocked by a pause still skips on resume`() {
        val tracker = tracker()
        tracker.decide(59_500L)
        assertEquals(Action.SKIP, tracker.decide(60_100L).action)
        // Paused before the seek landed: no seek happened.
        tracker.onSkipNotApplied()
        assertEquals(
            Action.WAIT,
            tracker.decide(
                60_100L,
                isPlaying = false,
                playWhenReady = false,
            ).action,
        )
        assertEquals(Action.SKIP, tracker.decide(60_300L).action)
    }

    @Test
    fun `last sliver of a segment plays out`() {
        // First check lands in the last 500ms (e.g. a short
        // segment): let it play out instead of seeking.
        assertEquals(Action.WAIT, tracker().decide(89_700L).action)
    }
}
