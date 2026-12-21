package vn.lobie.universemusic.models

import android.net.Uri
import androidx.compose.runtime.Immutable
import vn.lobie.universemusic.data.repositories.DatastoreRepository.UpdateChannel
import vn.lobie.universemusic.models.enums.PlaylistDisplay
import vn.lobie.universemusic.models.enums.ThemeMode

@Immutable
data class UniverseSettings(
    val updateChannel: UpdateChannel,
    val updateChecking: Boolean,
    val cookies: Cookies,
    val dataSyncId: String?,
    val useSpecialLanguage: Boolean,
    val useAudioOffload: Boolean,
    val keepScreenOn: Boolean,
    val sendPlaybackData: Boolean,
    val downloadOnMetered: Boolean,
    val offlineMode: Boolean,
    val exoPlayerCacheSizeMB: Int,
    val thumbnailCacheSizeMB: Int,
    val appVolume: Int,
    val themeMode: ThemeMode,
    val downloadLocation: Uri?,
    val playlistDisplay: PlaylistDisplay,
    val appLanguage: String = "",
    val contentCountry: String = "",
    val normalizeAudio: Boolean = true,
    val volumeDb: Int = 0,
    val infinitePlay: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val sourceYoutubeMusic: Boolean = true,
    val sourceYoutube: Boolean = true,
    val sourceInvidious: Boolean = true,
    val lyricsLrclib: Boolean = true,
    val lyricsBetterLyrics: Boolean = true,
    val lyricsOvh: Boolean = true,
    val lyricsGenius: Boolean = true,
    val lyricsYoutubeCaptions: Boolean = true,
    val sourcePiped: Boolean = true,
    val sourceSponsorBlock: Boolean = true,
    val sourceOrder: String =
        "youtube_music,youtube,piped,invidious,lrclib,better,captions,ovh,genius,sponsorblock",
) {
    val canTrack: Boolean get() = sendPlaybackData && !cookies.isEmpty()
}

