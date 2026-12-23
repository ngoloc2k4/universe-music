package vn.lobie.universemusic.core

/**
 * Source priority order handling for the source-management popup and
 * the lyrics providers.
 *
 * A stored order written by an older build can be missing sources
 * added later (Piped and SponsorBlock arrived after reordering did).
 * Filtering the stored order down to known keys without appending
 * the missing ones made those rows vanish from the popup entirely -
 * they could not be toggled, reordered or checked - and a lyrics
 * provider missing from the order never ran even when enabled.
 */
object SourceOrderLogic {

    /** All source keys, in default priority order. */
    val knownKeys: List<String> = listOf(
        "youtube_music",
        "youtube",
        "piped",
        "invidious",
        "lrclib",
        "better",
        "captions",
        "ovh",
        "genius",
        "sponsorblock",
    )

    /**
     * [stored] keys that are still known, de-duplicated, followed by
     * any [known] keys the stored order does not mention yet.
     */
    fun completeOrder(stored: List<String>, known: List<String>): List<String> {
        val kept = stored.filter { it in known }.distinct()
        return kept + known.filter { it !in kept }
    }

    /**
     * Reachability-check URL for a source key, or null for unknown
     * keys. Every known key has one: Piped and SponsorBlock were
     * missing here, so the check always reported them as down.
     */
    fun checkUrl(key: String): String? = when (key) {
        "youtube_music" -> "https://music.youtube.com"
        "youtube" -> "https://www.youtube.com"
        "piped" -> "https://piped.video"
        "invidious" -> "https://invidious.projectsegfau.lt"
        "lrclib" -> "https://lrclib.net"
        "better" -> "https://lyrics-api.betterlyrics.org"
        "captions" -> "https://www.youtube.com/api/timedtext"
        "ovh" -> "https://api.lyrics.ovh"
        "genius" -> "https://genius.com"
        "sponsorblock" -> "https://sponsor.ajay.app"
        else -> null
    }
}
