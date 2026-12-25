package vn.lobie.universemusic

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.audio.PlaybackRecovery

class PlaybackRecoveryTest {

    private val malformed =
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED

    @Test
    fun `malformed in video mode falls back to audio-only once`() {
        assertEquals(
            PlaybackRecovery.Action.FALLBACK_AUDIO_ONLY,
            PlaybackRecovery.decide(malformed, videoMode = true,
                alreadyFellBack = false, consecutiveSkips = 0),
        )
        // Already fell back on this track: skip instead of looping.
        assertEquals(
            PlaybackRecovery.Action.SKIP_TRACK,
            PlaybackRecovery.decide(malformed, videoMode = true,
                alreadyFellBack = true, consecutiveSkips = 0),
        )
    }

    @Test
    fun `malformed audio-only skips, capped, then stops`() {
        assertEquals(
            PlaybackRecovery.Action.SKIP_TRACK,
            PlaybackRecovery.decide(malformed, videoMode = false,
                alreadyFellBack = false, consecutiveSkips = 0),
        )
        assertEquals(
            PlaybackRecovery.Action.STOP,
            PlaybackRecovery.decide(malformed, videoMode = false,
                alreadyFellBack = false,
                consecutiveSkips = PlaybackRecovery.MAX_CONSECUTIVE_SKIPS),
        )
    }

    @Test
    fun `http error re-resolves fresh stream once, then skips capped`() {
        val http = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        assertEquals(
            PlaybackRecovery.Action.RETRY_FRESH_STREAM,
            PlaybackRecovery.decide(http, videoMode = false,
                alreadyFellBack = false, consecutiveSkips = 0,
                alreadyRetriedFreshStream = false),
        )
        // Fresh URL failed too: skip instead of retrying forever.
        assertEquals(
            PlaybackRecovery.Action.SKIP_TRACK,
            PlaybackRecovery.decide(http, videoMode = false,
                alreadyFellBack = false, consecutiveSkips = 0,
                alreadyRetriedFreshStream = true),
        )
        assertEquals(
            PlaybackRecovery.Action.STOP,
            PlaybackRecovery.decide(http, videoMode = false,
                alreadyFellBack = false,
                consecutiveSkips = PlaybackRecovery.MAX_CONSECUTIVE_SKIPS,
                alreadyRetriedFreshStream = true),
        )
    }

    @Test
    fun `fresh stream retry flag clears only once playback works`() {
        val clear = PlaybackRecovery::shouldClearFreshStreamRetry
        // Nothing armed: nothing to clear.
        assertFalse(clear(null, "a", 90_000, 10_000, 240_000))
        // Still at / just past the retry point: keep the flag so
        // retry -> READY -> HTTP error cannot loop.
        assertFalse(clear("a", "a", 10_000, 10_000, 240_000))
        assertFalse(clear("a", "a", 29_000, 10_000, 240_000))
        // Stable well past the retry point: a later expiry in
        // this track may retry anew.
        assertTrue(clear("a", "a", 31_000, 10_000, 240_000))
        // Paused at the retry point for any length of time: the
        // flag survives until playback actually progresses.
        assertFalse(clear("a", "a", 10_500, 10_000, 240_000))
        // Retry near the end can never get 20s past its point;
        // reaching the end proves the stream worked (repeat-one
        // has no following track change to clear it).
        assertFalse(clear("a", "a", 235_000, 230_000, 240_000))
        assertTrue(clear("a", "a", 239_000, 230_000, 240_000))
        // Moved to another track (or queue cleared): replaying
        // the failed track later earns a fresh retry.
        assertTrue(clear("a", "b", 0, 230_000, 240_000))
        assertTrue(clear("a", null, 0, 230_000, 240_000))
        // Unknown duration never counts as reaching the end.
        assertFalse(clear("a", "a", 15_000, 10_000, -9_223_372_036_854_775_807L))
    }

    @Test
    fun `decoder errors recover, network errors keep old handling`() {
        assertEquals(
            PlaybackRecovery.Action.FALLBACK_AUDIO_ONLY,
            PlaybackRecovery.decide(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                videoMode = true, alreadyFellBack = false, consecutiveSkips = 0),
        )
        assertNull(
            PlaybackRecovery.decide(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                videoMode = true, alreadyFellBack = false, consecutiveSkips = 0),
        )
    }
}
