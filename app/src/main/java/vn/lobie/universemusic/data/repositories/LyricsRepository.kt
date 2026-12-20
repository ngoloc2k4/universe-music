package vn.lobie.universemusic.data.repositories

import vn.lobie.universemusic.models.Song
import vn.lobie.universemusic.models.lyrics.Lyrics
import vn.lobie.universemusic.models.lyrics.LyricsProvider
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import vn.lobie.universemusic.models.lyrics.providers.BetterLyricsProvider
import vn.lobie.universemusic.models.lyrics.providers.LrcLibProvider
import vn.lobie.universemusic.models.lyrics.providers.GeniusProvider
import vn.lobie.universemusic.models.lyrics.providers.LyricsOvhProvider
import vn.lobie.universemusic.models.lyrics.providers.YoutubeCaptionsProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Multi-source free lyrics: LRCLIB and BetterLyrics (synced) plus
 * lyrics.ovh (plain) run in parallel. A synced result always wins;
 * otherwise the first plain result in provider order is used. One
 * provider failing or timing out never blocks the others.
 */
class LyricsRepository(
    private val providers: List<LyricsProvider>? = null
) {
    private fun activeProviders(): List<LyricsProvider> {
        providers?.let { return it }
        val prefs = vn.lobie.universemusic.core.SourcePrefs
        return buildList {
            if (prefs.lyricsLrclib) add(LrcLibProvider())
            if (prefs.lyricsBetterLyrics) add(BetterLyricsProvider())
            if (prefs.lyricsYoutubeCaptions) add(YoutubeCaptionsProvider())
            if (prefs.lyricsOvh) add(LyricsOvhProvider())
            if (prefs.lyricsGenius) add(GeniusProvider())
        }
    }
    suspend fun getLyrics(song: Song): Lyrics? = coroutineScope {
        val query = LyricsQuery.fromSong(song)
        val deferred = activeProviders().map { provider ->
            async {
                runCatching {
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                        provider.getLyrics(query)
                    }
                }.getOrNull()
            }
        }
        val results = deferred.map { it.await() }
        results.firstOrNull { it?.hasSynced == true }
            ?: results.firstOrNull { it != null }
    }

    companion object {
        private const val PROVIDER_TIMEOUT_MS = 8_000L
    }
}
