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
        return shelves.distinctBy { it.title }
    }

    private fun parseItem(element: JsonElement): Song? {
        val obj = element as? JsonObject ?: return null
        val renderer = (obj["musicTwoRowItemRenderer"] as? JsonObject)
            ?: (obj["musicResponsiveListItemRenderer"] as? JsonObject)
            ?: return null
        val videoId = findVideoId(renderer) ?: return null
        val title = textOf(renderer["title"])
            .ifBlank { textOf(renderer["flexColumns"]) }
        if (title.isBlank()) return null
        val subtitle = textOf(renderer["subtitle"])
        val thumb = findThumbnail(renderer)
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        return Song(
            youtubeId = videoId,
            title = title,
            artists = subtitle.ifBlank { "YouTube Music" },
            duration = "",
            thumbnailHref = thumb
        )
    }

    private fun findVideoId(element: JsonElement): String? {
        var found: String? = null
        walk(element) { obj ->
            if (found == null) {
                val watch = obj["watchEndpoint"] as? JsonObject
                found = watch?.get("videoId")?.jsonPrimitive?.contentOrNull
                    ?: obj["videoId"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.length == 11 }
            }
        }
        return found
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
        val parts = mutableListOf<String>()
        walk(element) { o ->
            o["text"]?.jsonPrimitive?.contentOrNull?.let { parts.add(it) }
        }
        return parts.joinToString("").trim()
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
