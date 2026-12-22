package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.lobie.universemusic.core.youtube.HomeFeed

class HomeFeedTest {
    private val body = """
        {"contents":{"sectionListRenderer":{"contents":[
          {"musicCarouselShelfRenderer":{
            "header":{"musicCarouselShelfBasicHeaderRenderer":{
              "title":{"runs":[{"text":"Quick picks"}]}}},
            "contents":[
              {"musicTwoRowItemRenderer":{
                "title":{"runs":[{"text":"Song One"}]},
                "subtitle":{"runs":[
                  {"text":"Song"},{"text":" • "},
                  {"text":"Artist A"},{"text":" • "},
                  {"text":"Album X"},{"text":" • "},
                  {"text":"3:45"}]},
                "navigationEndpoint":{"watchEndpoint":{
                  "videoId":"aaaaaaaaaaa"}},
                "thumbnailRenderer":{"musicThumbnailRenderer":{
                  "thumbnail":{"thumbnails":[
                    {"url":"https://example.com/a.jpg"}]}}}
              }},
              {"musicTwoRowItemRenderer":{
                "title":{"runs":[{"text":"Album Card"}]},
                "subtitle":{"runs":[
                  {"text":"Album"},{"text":" • "},
                  {"text":"Artist B"}]},
                "navigationEndpoint":{"browseEndpoint":{
                  "browseId":"MPREb_album"}},
                "overlay":{"musicItemThumbnailOverlayRenderer":{
                  "content":{"musicPlayButtonRenderer":{
                    "playNavigationEndpoint":{"watchEndpoint":{
                      "videoId":"bbbbbbbbbbb"}}}}}}
              }},
              {"musicResponsiveListItemRenderer":{
                "flexColumns":[
                  {"musicResponsiveListItemFlexColumnRenderer":{
                    "text":{"runs":[{"text":"Song Two"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer":{
                    "text":{"runs":[
                      {"text":"Artist C"},{"text":" • "},
                      {"text":"Album Y"},{"text":" • "},
                      {"text":"4:02"}]}}}
                ],
                "playlistItemData":{"videoId":"ccccccccccc"}
              }}
            ]
          }}
        ]}}}
    """.trimIndent()

    @Test
    fun `only real songs parse, with clean title artist duration`() {
        val shelves = HomeFeed.parse(body)
        assertEquals(1, shelves.size)
        assertEquals("Quick picks", shelves[0].title)
        val songs = shelves[0].songs
        // The album card is skipped even though its play overlay
        // carries a first-track videoId.
        assertEquals(
            listOf("aaaaaaaaaaa", "ccccccccccc"),
            songs.map { it.youtubeId }
        )
        assertEquals("Song One", songs[0].title)
        assertEquals("Artist A", songs[0].artists)
        assertEquals("3:45", songs[0].duration)
        // Responsive item: title is flex column 0 only, not every
        // text run glued together.
        assertEquals("Song Two", songs[1].title)
        assertEquals("Artist C", songs[1].artists)
        assertEquals("4:02", songs[1].duration)
    }

    @Test
    fun `garbage body parses to no shelves`() {
        assertEquals(emptyList<Any>(), HomeFeed.parse("not json"))
        assertEquals(emptyList<Any>(), HomeFeed.parse("{}"))
    }
}
