package vn.lobie.universemusic

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
