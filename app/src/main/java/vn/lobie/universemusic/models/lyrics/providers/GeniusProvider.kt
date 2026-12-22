package vn.lobie.universemusic.models.lyrics.providers

import vn.lobie.universemusic.core.UniverseHttpClient
import vn.lobie.universemusic.core.helpers.LogHelper
import vn.lobie.universemusic.models.lyrics.Lyrics
import vn.lobie.universemusic.models.lyrics.LyricsProvider
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.text.Normalizer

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
                // Only a hit whose title and artist actually match:
                // the first *-lyrics result is often another song,
                // and wrong lyrics are worse than none.
                val songUrl = GeniusLyricsParser.pickSongUrl(searchBody, query)
                    ?: return@withContext null
                val page = fetch(songUrl) ?: return@withContext null
                GeniusLyricsParser.extractPlainText(page)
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

/** Pure parsing for Genius search results and lyrics pages. */
internal object GeniusLyricsParser {

    private data class Candidate(
        val url: String,
        val title: String,
        val artist: String,
    )

    /**
     * Picks the search hit that matches [query]: normalized title
     * (diacritic-insensitive, bracketed decorations and feat. credits
     * stripped) must equal the query title, and the artist must match
     * when both sides name one. Returns null when nothing matches
     * instead of guessing the first result.
     */
    fun pickSongUrl(searchBody: String, query: LyricsQuery): String? {
        val root = runCatching { Json.parseToJsonElement(searchBody) }
            .getOrNull() ?: return null
        val candidates = mutableListOf<Candidate>()
        fun visit(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    candidateFrom(element)?.let { candidates += it }
                    element.values.forEach(::visit)
                }
                is JsonArray -> element.forEach(::visit)
                else -> Unit
            }
        }
        visit(root)
        return candidates
            .mapNotNull { candidate ->
                matchScore(candidate, query)?.let { score -> score to candidate.url }
            }
            .maxByOrNull { it.first }
            ?.second
    }

    private fun candidateFrom(obj: JsonObject): Candidate? {
        val url = obj.stringField("url")
            ?.takeIf { it.startsWith("https://genius.com/") && it.endsWith("-lyrics") }
            ?: return null
        val title = obj.stringField("title") ?: return null
        val artist = obj.stringField("artist_names")
            ?: (obj["primary_artist"] as? JsonObject)?.stringField("name")
            ?: ""
        return Candidate(url, title, artist)
    }

    private fun JsonObject.stringField(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun matchScore(candidate: Candidate, query: LyricsQuery): Int? {
        val queryTitle = normalize(query.title)
        if (queryTitle.isEmpty()) return null
        if (normalize(cleanCandidateTitle(candidate.title)) != queryTitle) return null
        val queryArtist = normalize(query.artist)
        val candidateArtist = normalize(candidate.artist)
        return when {
            queryArtist.isEmpty() || candidateArtist.isEmpty() -> 1
            candidateArtist == queryArtist -> 3
            // "Artist & Guest" still matches the primary artist.
            " $candidateArtist ".contains(" $queryArtist ") -> 2
            " $queryArtist ".contains(" $candidateArtist ") -> 2
            else -> null
        }
    }

    private fun cleanCandidateTitle(raw: String): String = raw
        .replace(BRACKETED_SEGMENT, " ")
        .replace(FEAT_CREDIT, " ")
        .trim()

    /** Lowercase, diacritics stripped, words separated by one space. */
    private fun normalize(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .replace('đ', 'd').replace('Đ', 'D')
            .lowercase()
            .replace(NON_WORD, " ")
            .trim()

    /**
     * Extracts the text of every data-lyrics-container block. The
     * blocks contain nested divs (annotation links and the like), so
     * the closing tag is found by counting div depth; a non-greedy
     * regex up to the first </div> truncates the lyrics there.
     */
    fun extractPlainText(page: String): String? {
        val containers = mutableListOf<String>()
        for (open in CONTAINER_OPEN.findAll(page)) {
            val start = open.range.last + 1
            var depth = 1
            var end = -1
            for (tag in DIV_TAG.findAll(page, start)) {
                when {
                    tag.groupValues[1] == "/" -> {
                        depth--
                        if (depth == 0) {
                            end = tag.range.first
                            break
                        }
                    }
                    tag.groupValues[2] != "/" -> depth++
                }
            }
            if (end > start) containers += page.substring(start, end)
        }
        if (containers.isEmpty()) return null
        return containers.joinToString("\n") { htmlToText(it) }
            .replace(BLANK_LINES, "\n\n")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun htmlToText(html: String): String = html
        .replace(BREAK_TAG, "\n")
        .replace(ANY_TAG, "")
        .replace("&nbsp;", " ")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#x27;", "'")
        .replace(NUMERIC_ENTITY) { match ->
            val body = match.groupValues[1]
            val code = if (body.startsWith("x", ignoreCase = true)) {
                body.drop(1).toIntOrNull(16)
            } else {
                body.toIntOrNull()
            }
            if (code != null && code in 1..0x10FFFF) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        }
        .replace("&amp;", "&")
        .lineSequence()
        .map { it.trim() }
        .joinToString("\n")

    private val BRACKETED_SEGMENT = Regex("""[\[(][^\])]*[\])]""")
    private val FEAT_CREDIT = Regex(
        """\b(feat\.?|ft\.?|featuring)\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val COMBINING_MARKS = Regex("""\p{Mn}+""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val CONTAINER_OPEN = Regex(
        """<div\b[^>]*data-lyrics-container="true"[^>]*>"""
    )
    private val DIV_TAG = Regex("""<(/?)div\b[^>]*?(/?)>""")
    private val BREAK_TAG = Regex("""<br[^>]*>""")
    private val ANY_TAG = Regex("""<[^>]+>""")
    private val NUMERIC_ENTITY = Regex("""&#(x[0-9a-fA-F]+|\d+);""")
    private val BLANK_LINES = Regex("""\n{3,}""")
}
