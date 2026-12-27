package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.core.youtube.StreamFormats

class StreamFormatsTest {
    @Test
    fun `audio cache keys differ per codec, stable per format`() {
        val id = "IaFz0USLF8o"
        assertNotEquals(
            StreamFormats.audioCacheKey(id, "audio/mp4; codecs=\"mp4a.40.2\""),
            StreamFormats.audioCacheKey(id, "audio/webm; codecs=\"opus\""),
        )
        assertEquals(
            StreamFormats.audioCacheKey(id, "audio/mp4; codecs=\"mp4a.40.2\""),
            StreamFormats.audioCacheKey(id, "audio/mp4; codecs=\"mp4a.40.5\""),
        )
    }

    @Test
    fun `stream cache freshness follows signed url expiry`() {
        val resolvedAt = 1_700_000_000_000L
        // expire= is epoch seconds, six hours after resolving.
        val expireSec = resolvedAt / 1000 + 6 * 3600
        val url = "https://rr1---sn.googlevideo.com/videoplayback" +
            "?expire=$expireSec&itag=140"
        assertTrue(
            StreamFormats.isStreamCacheFresh(
                url, resolvedAt, resolvedAt + 3600_000
            )
        )
        // Inside the safety margin before expiry: refresh already.
        assertFalse(
            StreamFormats.isStreamCacheFresh(
                url, resolvedAt,
                expireSec * 1000 - StreamFormats.EXPIRY_SAFETY_MS + 1
            )
        )
        assertFalse(
            StreamFormats.isStreamCacheFresh(
                url, resolvedAt, expireSec * 1000 + 1
            )
        )
        // No expiry in URL (proxy): conservative TTL from resolve.
        val proxy = "https://piped.example/audio"
        assertTrue(
            StreamFormats.isStreamCacheFresh(
                proxy, resolvedAt,
                resolvedAt + StreamFormats.DEFAULT_TTL_MS - 1
            )
        )
        assertFalse(
            StreamFormats.isStreamCacheFresh(
                proxy, resolvedAt,
                resolvedAt + StreamFormats.DEFAULT_TTL_MS + 1
            )
        )
        // Downloaded file never expires.
        assertTrue(
            StreamFormats.isStreamCacheFresh(
                "/data/song.m4a", resolvedAt, resolvedAt + 86_400_000L * 365
            )
        )
    }

    @Test
    fun `codec family sanitises mime types`() {
        assertEquals("mp4a", StreamFormats.codecFamily("audio/mp4; codecs=\"mp4a.40.2\""))
        assertEquals("opus", StreamFormats.codecFamily("audio/webm; codecs=\"opus\""))
        assertEquals("mp4", StreamFormats.codecFamily("audio/mp4"))
        assertEquals("unknown", StreamFormats.codecFamily(""))
    }
}
