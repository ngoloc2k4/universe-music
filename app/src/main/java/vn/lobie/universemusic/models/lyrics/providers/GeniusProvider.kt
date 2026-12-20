package vn.lobie.universemusic.models.lyrics.providers

import vn.lobie.universemusic.core.UniverseHttpClient
import vn.lobie.universemusic.core.helpers.LogHelper
import vn.lobie.universemusic.models.lyrics.Lyrics
import vn.lobie.universemusic.models.lyrics.LyricsProvider
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** Genius: public search endpoint + lyrics page, plain lyrics. */
class GeniusProvider : LyricsProvider {
    override val name = "Genius"

    override suspend fun getLyrics(query: LyricsQuery): Lyrics? =
        withContext(Dispatchers.IO) {
            try {
                val searchUrl = "https://genius.com/api/search/multi".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", "${query.artist} ${query.title}")
                    .build()
                val searchBody = fetch(searchUrl.toString()) ?: return@withContext null
                val songUrl = Regex(""""url":"(https://genius\.com/[^"]*-lyrics)"""")
                    .find(searchBody)?.groupValues?.get(1)
                    ?: return@withContext null
                val page = fetch(songUrl) ?: return@withContext null
                val containers = Regex(
                    """data-lyrics-container="true"[^>]*>(.*?)</div>""",
                    RegexOption.DOT_MATCHES_ALL
                ).findAll(page).map { it.groupValues[1] }.toList()
                if (containers.isEmpty()) return@withContext null
                val plain = containers.joinToString("\n") { html ->
                    html.replace(Regex("<br[^>]*>"), "\n")
                        .replace(Regex("<[^>]+>"), "")
                        .replace("&amp;", "&").replace("&quot;", "\"")
                        .replace("&#x27;", "'").replace("&apos;", "'")
                }.trim()
                plain.takeIf { it.isNotBlank() }
                    ?.let { Lyrics(lines = emptyList(), unsyncedLyrics = it) }
            } catch (e: Exception) {
                LogHelper.printe(e.message.toString())
                null
            }
        }

    private fun fetch(url: String): String? {
        val request = Request.Builder()
            .header("User-Agent", "Mozilla/5.0 (Android) UniverseMusic")
            .url(url).build()
        return UniverseHttpClient.client.newCall(request).execute().use {
            if (it.isSuccessful) it.body.string() else null
        }
    }
}
