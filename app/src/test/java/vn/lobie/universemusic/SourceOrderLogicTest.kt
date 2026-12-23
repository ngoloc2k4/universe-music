package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.core.SourceOrderLogic

class SourceOrderLogicTest {

    @Test
    fun `stored order missing newer sources gets them appended`() {
        val stored = listOf(
            "youtube_music", "youtube", "invidious",
            "lrclib", "better", "captions", "ovh", "genius",
        )
        val order = SourceOrderLogic.completeOrder(stored, SourceOrderLogic.knownKeys)
        assertEquals(stored + listOf("piped", "sponsorblock"), order)
    }

    @Test
    fun `unknown and duplicate keys are dropped`() {
        val order = SourceOrderLogic.completeOrder(
            listOf("genius", "soundcloud", "genius", "lrclib"),
            listOf("lrclib", "genius"),
        )
        assertEquals(listOf("genius", "lrclib"), order)
    }

    @Test
    fun `empty stored order falls back to known order`() {
        assertEquals(
            SourceOrderLogic.knownKeys,
            SourceOrderLogic.completeOrder(emptyList(), SourceOrderLogic.knownKeys),
        )
    }

    @Test
    fun `every known source has an https check url`() {
        for (key in SourceOrderLogic.knownKeys) {
            val url = SourceOrderLogic.checkUrl(key)
            assertNotNull("no check url for $key", url)
            assertTrue(url!!.startsWith("https://"))
        }
        assertNull(SourceOrderLogic.checkUrl("soundcloud"))
    }
}
