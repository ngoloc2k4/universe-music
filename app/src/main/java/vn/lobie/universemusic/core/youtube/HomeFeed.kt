package vn.lobie.universemusic.core.youtube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import vn.lobie.universemusic.models.Song
import vn.lobie.universemusic.ui.screens.home.HomeShelf

/**
 * Real YouTube Music home feed (FEmusic_home), SimpMusic-style:
 * parse musicCarouselShelfRenderer shelves with their songs instead
 * of inventing homepage content from search queries.
 *
 * Only items that are actual songs/videos become [Song]s. Album,
 * playlist and artist cards also appear on the home feed; their
 * play button carries a watch endpoint for the first track, so
 * scraping any videoId in the renderer would turn an album card
 * into a "song" with the album title and wrong metadata. The
 * item's own navigation endpoint decides: watch = song,
 * browse = album/playlist/artist card, skipped here.
 */
object HomeFeed {
    fun parse(body: String): List<HomeShelf> {
        val root = runCatching { Json.parseToJsonElement(body) }
            .getOrNull() ?: return emptyList()
        val shelves = mutableListOf<HomeShelf>()
        walk(root) { obj ->
            val shelf = obj["musicCarouselShelfRenderer"] as? JsonObject
                ?: return@walk
            val title = textOf(
                (shelf["header"] as? JsonObject)
                    ?.get("musicCarouselShelfBasicHeaderRenderer")
                    ?.let { (it as? JsonObject)?.get("title") }
            ).ifBlank { return@walk }
            val songs = mutableListOf<Song>()
            val contents = shelf["contents"] as? JsonArray ?: return@walk
            for (item in contents) {
                parseItem(item)?.let { songs.add(it) }
            }
            if (songs.isNotEmpty()) {
                shelves.add(
                    HomeShelf(
                        title,
                        songs.distinctBy { it.youtubeId }.take(40)
                    )
                )
            }
        }
        return shelves.distinctBy { it.title.lowercase() }
    }

    private fun parseItem(element: JsonElement): Song? {
        val obj = element as? JsonObject ?: return null
        val renderer = (obj["musicTwoRowItemRenderer"] as? JsonObject)
            ?: (obj["musicResponsiveListItemRenderer"] as? JsonObject)
            ?: return null
        val videoId = songVideoId(renderer) ?: return null

        // Two-row items carry title/subtitle directly. Responsive
        // list items carry flex columns: [0] is the title,
        // [1] is "artist • album • duration". Reading every text
        // run in flexColumns would glue all of that into the title.
        val flex = renderer["flexColumns"] as? JsonArray
        val title = textOf(renderer["title"])
            .ifBlank { flexColumnText(flex, 0) }
        if (title.isBlank()) return null
        val subtitle = textOf(renderer["subtitle"])
            .ifBlank { flexColumnText(flex, 1) }
        val (artists, duration) = parseSubtitle(subtitle)
        val thumb = findThumbnail(renderer)
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        return Song(
            youtubeId = videoId,
            title = title,
            artists = artists.ifBlank { "YouTube Music" },
            duration = duration,
            thumbnailHref = thumb
        )
    }

    /**
     * The videoId only when this item itself is a song/video:
     * its navigation endpoint is a watch endpoint, or it carries
     * playlistItemData (responsive items inside a playlist).
     * Browse-endpoint cards (album/playlist/artist) return null
     * even though their play overlay knows a first-track videoId.
     */
    private fun songVideoId(renderer: JsonObject): String? {
        val nav = renderer["navigationEndpoint"] as? JsonObject
        if (nav != null) {
            val watch = nav["watchEndpoint"] as? JsonObject
                ?: return null
            return watch["videoId"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
        }
        val itemData = renderer["playlistItemData"] as? JsonObject
        return itemData?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
    }

    private fun flexColumnText(flex: JsonArray?, index: Int): String {
        val column = flex?.getOrNull(index) as? JsonObject ?: return ""
        val renderer = column["musicResponsiveListItemFlexColumnRenderer"]
            as? JsonObject ?: return ""
        return textOf(renderer["text"])
    }

    /**
     * Subtitles look like "Song • Artist • Album • 3:45",
     * "Artist • 1.2M views" or "Artist • Album • 3:45".
     * Returns the artist segment and the duration segment.
     */
    private fun parseSubtitle(subtitle: String): Pair<String, String> {
        val parts = subtitle.split("•", "·")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "" to ""
        val duration = parts.lastOrNull()
            ?.takeIf { it.matches(Regex("""\d+(:\d{2})+""")) }
            .orEmpty()
        val typeWords = setOf(
            "song", "video", "album", "playlist", "single", "ep",
            "bài hát"
        )
        val artistParts = parts
            .dropWhile { it.lowercase() in typeWords }
            .filter { it != duration }
        // First remaining segment is the artist; the rest is
        // album/views noise that does not belong in artists.
        return (artistParts.firstOrNull().orEmpty()) to duration
    }

    private fun findThumbnail(element: JsonElement): String? {
        var found: String? = null
        walk(element) { obj ->
            if (found == null) {
                val thumbs = obj["thumbnails"] as? JsonArray
                val last = thumbs?.lastOrNull() as? JsonObject
                found = last?.get("url")?.jsonPrimitive?.contentOrNull
            }
        }
        return found
    }

    private fun textOf(element: JsonElement?): String {
        if (element == null) return ""
        val obj = element as? JsonObject
        if (obj != null) {
            val runs = obj["runs"] as? JsonArray
            if (runs != null) {
                return runs.joinToString("") {
                    (it as? JsonObject)?.get("text")
                        ?.jsonPrimitive?.contentOrNull.orEmpty()
                }.trim()
            }
            obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let {
                return it.trim()
            }
        }
        return ""
    }

    private fun walk(element: JsonElement, visit: (JsonObject) -> Unit) {
        when (element) {
            is JsonObject -> {
                visit(element)
                element.values.forEach { walk(it, visit) }
            }
            is JsonArray -> element.forEach { walk(it, visit) }
            else -> Unit
        }
    }
}
