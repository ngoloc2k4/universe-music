package vn.lobie.universemusic.models.lyrics.providers

import vn.lobie.universemusic.core.UniverseHttpClient
import vn.lobie.universemusic.core.helpers.LogHelper
import vn.lobie.universemusic.models.lyrics.Lyrics
import vn.lobie.universemusic.models.lyrics.SyncedLine
import vn.lobie.universemusic.models.lyrics.LyricsProvider
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** YouTube captions (timedtext) of the video itself, synced. */
class YoutubeCaptionsProvider : LyricsProvider {
    override val name = "YouTube captions"

    override suspend fun getLyrics(query: LyricsQuery): Lyrics? =
        withContext(Dispatchers.IO) {
            if (query.videoId.isBlank()) return@withContext null
            try {
                val list = fetch(
                    "https://www.youtube.com/api/timedtext" +
                        "?type=list&v=${query.videoId}"
                ) ?: return@withContext null
                val lang = Regex("""lang_code="([^"]+)"""")
                    .findAll(list).map { it.groupValues[1] }.toList()
                    .firstOrNull { it.startsWith("vi") }
                    ?: Regex("""lang_code="([^"]+)"""")
                        .find(list)?.groupValues?.get(1)
                    ?: return@withContext null
                val xml = fetch(
                    "https://www.youtube.com/api/timedtext" +
                        "?lang=$lang&v=${query.videoId}&fmt=srv3"
                ) ?: return@withContext null
                val lines = Regex(
                    """<p t="(\d+)"[^>]*>(.*?)</p>""",
                    RegexOption.DOT_MATCHES_ALL
                ).findAll(xml).mapNotNull { match ->
                    val text = match.groupValues[2]
                        .replace(Regex("<[^>]+>"), "")
                        .replace("&amp;", "&").replace("&quot;", "\"")
                        .replace("&#39;", "'").trim()
                    if (text.isBlank()) null
                    else SyncedLine(
                        timeMs = match.groupValues[1].toLong(),
                        text = text
                    )
                }.toList()
                lines.takeIf { it.size >= 4 }?.let { Lyrics(lines = it, unsyncedLyrics = null) }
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
