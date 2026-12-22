package vn.lobie.universemusic

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.data.repositories.raceLyricsProviders
import vn.lobie.universemusic.models.lyrics.Lyrics
import vn.lobie.universemusic.models.lyrics.LyricsProvider
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import vn.lobie.universemusic.models.lyrics.SyncedLine

class LyricsRepositoryTest {

    private val query = LyricsQuery(title = "Song", artist = "Artist", durationMs = 0)

    private class FakeProvider(
        override val name: String,
        private val delayMs: Long,
        private val result: Lyrics?,
    ) : LyricsProvider {
        override suspend fun getLyrics(query: LyricsQuery): Lyrics? {
            delay(delayMs)
            return result
        }
    }

    private fun synced(text: String) =
        Lyrics(lines = listOf(SyncedLine(timeMs = 0L, text = text)), unsyncedLyrics = null)

    private fun plain(text: String) =
        Lyrics(lines = emptyList(), unsyncedLyrics = text)

    @Test
    fun `synced result returns without waiting for slow plain sources`() = runBlocking {
        val synced = synced("timed")
        val start = System.nanoTime()
        val result = raceLyricsProviders(
            providers = listOf(
                FakeProvider("slow-plain", delayMs = 5_000, result = plain("plain")),
                FakeProvider("fast-synced", delayMs = 10, result = synced),
            ),
            query = query,
            timeoutMs = 8_000,
        )
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertSame(synced, result)
        assertTrue("took ${elapsedMs}ms", elapsedMs < 2_000)
    }

    @Test
    fun `plain fallback keeps provider order over arrival order`() = runBlocking {
        val first = plain("first provider")
        val result = raceLyricsProviders(
            providers = listOf(
                FakeProvider("slow-first", delayMs = 150, result = first),
                FakeProvider("fast-second", delayMs = 10, result = plain("second provider")),
                FakeProvider("empty", delayMs = 10, result = null),
            ),
            query = query,
            timeoutMs = 8_000,
        )
        assertSame(first, result)
    }

    @Test
    fun `hanging provider does not block plain result past the deadline`() = runBlocking {
        val plain = plain("plain")
        val start = System.nanoTime()
        val result = raceLyricsProviders(
            providers = listOf(
                FakeProvider("hanging", delayMs = 5_000, result = synced("too late")),
                FakeProvider("fast-plain", delayMs = 10, result = plain),
            ),
            query = query,
            timeoutMs = 300,
        )
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertSame(plain, result)
        assertTrue("took ${elapsedMs}ms", elapsedMs < 2_000)
    }

    @Test
    fun `no providers or no results means no lyrics`() = runBlocking {
        assertNull(raceLyricsProviders(emptyList(), query, timeoutMs = 100))
        val result = raceLyricsProviders(
            providers = listOf(FakeProvider("empty", delayMs = 10, result = null)),
            query = query,
            timeoutMs = 8_000,
        )
        assertNull(result)
        assertEquals("Song", query.title)
    }
}
