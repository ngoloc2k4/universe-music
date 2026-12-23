package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.core.youtube.StreamFormats
import vn.lobie.universemusic.core.youtube.VideoRendition

class StreamFormatsTest {
    private fun rendition(height: Int, mime: String, bitrate: Int) =
        VideoRendition(height, height * 16 / 9, bitrate, mime, "https://example.com/$height")

    @Test
    fun `one rendition per height, avc preferred, capped at 1080`() {
        val selected = StreamFormats.selectRenditions(
            listOf(
                rendition(720, "video/webm; codecs=vp9", 2_000_000),
                rendition(720, "video/mp4; codecs=avc1", 1_500_000),
                rendition(360, "video/mp4; codecs=avc1", 600_000),
                rendition(1440, "video/webm; codecs=vp9", 8_000_000),
                rendition(1080, "video/mp4; codecs=avc1", 4_000_000),
            )
        )
        assertEquals(listOf(360, 720, 1080), selected.map { it.height })
        assertEquals("video/mp4; codecs=avc1", selected[1].mimeType)
    }

    @Test
    fun `cache keys differ per height and codec, stable per format`() {
        val id = "IaFz0USLF8o"
        val avc720 = rendition(720, "video/mp4; codecs=\"avc1.640028\"", 1_500_000)
        val avc360 = rendition(360, "video/mp4; codecs=\"avc1.64001f\"", 600_000)
        val vp9_720 = rendition(720, "video/webm; codecs=\"vp9\"", 1_200_000)

        assertNotEquals(
            StreamFormats.videoCacheKey(id, avc720),
            StreamFormats.videoCacheKey(id, avc360),
        )
        assertNotEquals(
            StreamFormats.videoCacheKey(id, avc720),
            StreamFormats.videoCacheKey(id, vp9_720),
        )
        // Same format re-resolved later: same key, cache still hits.
        assertEquals(
            StreamFormats.videoCacheKey(id, avc720),
            StreamFormats.videoCacheKey(id, avc720.copy(url = "https://example.com/new")),
        )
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
        assertEquals("avc1", StreamFormats.codecFamily("video/mp4; codecs=\"avc1.640028\""))
        assertEquals("opus", StreamFormats.codecFamily("audio/webm; codecs=\"opus\""))
        assertEquals("mp4", StreamFormats.codecFamily("video/mp4"))
        assertEquals("unknown", StreamFormats.codecFamily(""))
    }
}
