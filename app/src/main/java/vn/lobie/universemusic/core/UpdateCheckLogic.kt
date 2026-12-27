package vn.lobie.universemusic.core

/**
 * Pure update-availability decisions for VersionManager.
 *
 * The installed version name of a beta build is
 * "1.17.0-beta.78" (store/diagnostic flavors append another
 * suffix). Splitting that on "." and parsing every part as an
 * integer throws on "0-beta", so a beta install switched to the
 * Stable channel failed every update check instead of offering
 * the stable release. The ignore list was also compared against
 * the installed version on the Stable channel, while the dialog
 * stores the incoming version there, so ignoring a stable update
 * never suppressed it.
 */
object UpdateCheckLogic {

    /** Numeric core of a version name: "1.17.0-beta.78" -> [1, 17, 0]. */
    fun versionParts(version: String): List<Int> =
        version.substringBefore('-')
            .split('.')
            .mapNotNull { it.trim().toIntOrNull() }

    /** True for beta/prerelease builds: "1.17.0-beta.78", "1.17.0-beta". */
    fun isPrerelease(version: String): Boolean =
        version.substringAfter('-', "").startsWith("beta")

    /**
     * Whether stable release [incoming] is newer than the
     * installed [installed] version. Equal numeric cores still
     * count when the installed build is a beta of that release:
     * the stable 1.17.0 supersedes 1.17.0-beta.78.
     */
    fun isNewerStable(incoming: String, installed: String): Boolean {
        val incomingParts = versionParts(incoming)
        val installedParts = versionParts(installed)
        if (incomingParts.isEmpty()) return false
        if (installedParts.isEmpty()) return true
        val maxLength = maxOf(incomingParts.size, installedParts.size)
        for (i in 0 until maxLength) {
            val inc = incomingParts.getOrElse(i) { 0 }
            val cur = installedParts.getOrElse(i) { 0 }
            when {
                inc > cur -> return true
                inc < cur -> return false
            }
        }
        return isPrerelease(installed) && !isPrerelease(incoming)
    }

    /**
     * Download URL of the standalone APK among a release's
     * assets, or null when the release carries none. Asset names
     * changed on 27/12/2026 (UniverseMusic.apk ->
     * UniverseMusic_v1.17.0_beta84.apk, stable
     * UniverseMusic_v1.17.0.apk), so a hardcoded asset name in
     * the download URL 404s; pick from the assets the API
     * actually returned instead. The store flavor
     * (...-store.apk) has the updater disabled and is never the
     * in-app update.
     */
    fun pickApkDownloadUrl(
        assets: List<Pair<String, String>>,
    ): String? {
        val apks = assets.filter { (name, _) ->
            name.endsWith(".apk", ignoreCase = true) &&
                !name.contains("-store", ignoreCase = true)
        }
        return (apks.firstOrNull { (name, _) ->
            name.startsWith("UniverseMusic", ignoreCase = true)
        } ?: apks.firstOrNull())?.second
    }

    /**
     * Whether an update should be offered. [incomingId] is what
     * the update dialog stores when the user taps Ignore (the
     * release version on Stable, the release commit on Beta), so
     * the ignore list must be checked against it, not against the
     * installed build. A manual check always offers the update.
     */
    fun shouldOfferUpdate(
        isNewer: Boolean,
        incomingId: String,
        ignoredIds: Collection<String>,
        manualCheck: Boolean,
    ): Boolean =
        isNewer && (manualCheck || incomingId !in ignoredIds)
}
