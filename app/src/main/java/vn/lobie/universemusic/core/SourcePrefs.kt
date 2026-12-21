package vn.lobie.universemusic.core

import vn.lobie.universemusic.models.UniverseSettings

/** Latest source toggles, mirrored from Settings for data-layer use. */
object SourcePrefs {
    @Volatile var sourceYoutubeMusic = true
    @Volatile var sourceYoutube = true
    @Volatile var sourceInvidious = true
    @Volatile var lyricsLrclib = true
    @Volatile var lyricsBetterLyrics = true
    @Volatile var lyricsOvh = true
    @Volatile var lyricsGenius = true
    @Volatile var lyricsYoutubeCaptions = true
    @Volatile var crossfadeSeconds = 0
    @Volatile var sourcePiped = true
    @Volatile var sourceSponsorBlock = true
    @Volatile var sourceOrder: List<String> =
        listOf("youtube_music","youtube","invidious","lrclib","better","captions","ovh","genius")

    fun update(value: UniverseSettings) {
        sourceYoutubeMusic = value.sourceYoutubeMusic
        sourceYoutube = value.sourceYoutube
        sourceInvidious = value.sourceInvidious
        lyricsLrclib = value.lyricsLrclib
        lyricsBetterLyrics = value.lyricsBetterLyrics
        lyricsOvh = value.lyricsOvh
        lyricsGenius = value.lyricsGenius
        lyricsYoutubeCaptions = value.lyricsYoutubeCaptions
        crossfadeSeconds = value.crossfadeSeconds
        sourcePiped = value.sourcePiped
        sourceSponsorBlock = value.sourceSponsorBlock
        sourceOrder = value.sourceOrder.split(",").map { it.trim() }
            .filter { it.isNotBlank() }
    }
}
