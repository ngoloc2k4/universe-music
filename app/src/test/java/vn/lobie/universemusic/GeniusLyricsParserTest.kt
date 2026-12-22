package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import vn.lobie.universemusic.models.lyrics.providers.GeniusLyricsParser

class GeniusLyricsParserTest {

    private fun searchBody(vararg hits: String): String =
        """{"response":{"sections":[{"type":"song","hits":[${hits.joinToString(",")}]}]}}"""

    private fun hit(title: String, artist: String, slug: String): String =
        """{"result":{"title":"$title","artist_names":"$artist",""" +
            """"url":"https://genius.com/$slug-lyrics"}}"""

    @Test
    fun `first hit is skipped when it is another song`() {
        val body = searchBody(
            hit("Love Story", "Taylor Swift", "Taylor-swift-love-story"),
            hit("Love", "Taylor Swift", "Taylor-swift-love"),
        )
        val url = GeniusLyricsParser.pickSongUrl(
            body,
            LyricsQuery(title = "Love", artist = "Taylor Swift", durationMs = 0),
        )
        assertEquals("https://genius.com/Taylor-swift-love-lyrics", url)
    }

    @Test
    fun `vietnamese diacritics and decorations still match`() {
        val body = searchBody(
            hit("Nơi Này Có Anh (Remix)", "Sơn Tùng M-TP & Guest", "Son-tung-m-tp-noi-nay-co-anh"),
        )
        val url = GeniusLyricsParser.pickSongUrl(
            body,
            LyricsQuery(title = "Noi Nay Co Anh", artist = "Son Tung M-TP", durationMs = 0),
        )
        assertEquals("https://genius.com/Son-tung-m-tp-noi-nay-co-anh-lyrics", url)
    }

    @Test
    fun `same title by another artist does not match`() {
        val body = searchBody(hit("Hello", "Lionel Richie", "Lionel-richie-hello"))
        val url = GeniusLyricsParser.pickSongUrl(
            body,
            LyricsQuery(title = "Hello", artist = "Adele", durationMs = 0),
        )
        assertNull(url)
    }

    @Test
    fun `nested divs do not truncate the lyrics container`() {
        val page = """
            <div data-lyrics-container="true" class="Lyrics__Container">
              [Verse 1]<br>First line<br>
              <div class="ReferentFragment"><a href="/x">annotated line</a></div>
              After the nested div<br>Last &amp; final line
            </div>
            <div data-lyrics-container="true">[Chorus]<br>Chorus line</div>
            <div>Not lyrics</div>
        """.trimIndent()
        val text = GeniusLyricsParser.extractPlainText(page)
        assertTrue(text!!.contains("First line"))
        assertTrue(text.contains("annotated line"))
        assertTrue(text.contains("After the nested div"))
        assertTrue(text.contains("Last & final line"))
        assertTrue(text.contains("Chorus line"))
        assertTrue(!text.contains("Not lyrics"))
    }

    @Test
    fun `page without containers yields no lyrics`() {
        assertNull(GeniusLyricsParser.extractPlainText("<div>hello</div>"))
        assertNull(GeniusLyricsParser.pickSongUrl("not json", LyricsQuery("A", "B", 0)))
    }
}
