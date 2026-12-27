package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.core.UpdateCheckLogic

class UpdateCheckLogicTest {

    @Test
    fun `beta version names parse to their numeric core`() {
        assertEquals(listOf(1, 17, 0), UpdateCheckLogic.versionParts("1.17.0-beta.78"))
        assertEquals(listOf(1, 17, 0), UpdateCheckLogic.versionParts("1.17.0-beta"))
        assertEquals(listOf(1, 17, 0), UpdateCheckLogic.versionParts("1.17.0-beta.78-store"))
        assertEquals(listOf(1, 17, 0), UpdateCheckLogic.versionParts("1.17.0"))
        assertTrue(UpdateCheckLogic.isPrerelease("1.17.0-beta.78"))
        assertFalse(UpdateCheckLogic.isPrerelease("1.17.0"))
    }

    @Test
    fun `stable release supersedes its own beta`() {
        // The old split-and-parse threw NumberFormatException on
        // "0-beta", failing every Stable-channel check from a
        // beta install.
        assertTrue(UpdateCheckLogic.isNewerStable("1.17.0", "1.17.0-beta.78"))
        assertTrue(UpdateCheckLogic.isNewerStable("1.18.0", "1.17.0-beta.78"))
        assertFalse(UpdateCheckLogic.isNewerStable("1.16.0", "1.17.0-beta.78"))
        assertFalse(UpdateCheckLogic.isNewerStable("1.17.0", "1.17.0"))
        assertTrue(UpdateCheckLogic.isNewerStable("1.17.1", "1.17.0"))
        assertFalse(UpdateCheckLogic.isNewerStable("1.17.0", "1.17.1"))
    }

    @Test
    fun `ignored incoming version suppresses auto offer only`() {
        // The dialog stores the incoming version/commit on
        // Ignore; checking the installed version instead meant a
        // stable update was offered again on every launch.
        assertFalse(
            UpdateCheckLogic.shouldOfferUpdate(
                isNewer = true,
                incomingId = "1.18.0",
                ignoredIds = listOf("1.18.0"),
                manualCheck = false,
            )
        )
        assertTrue(
            UpdateCheckLogic.shouldOfferUpdate(
                isNewer = true,
                incomingId = "1.18.0",
                ignoredIds = listOf("1.18.0"),
                manualCheck = true,
            )
        )
        assertTrue(
            UpdateCheckLogic.shouldOfferUpdate(
                isNewer = true,
                incomingId = "1.19.0",
                ignoredIds = listOf("1.18.0"),
                manualCheck = false,
            )
        )
        assertFalse(
            UpdateCheckLogic.shouldOfferUpdate(
                isNewer = false,
                incomingId = "1.18.0",
                ignoredIds = emptyList(),
                manualCheck = true,
            )
        )
    }

    @Test
    fun `apk asset is picked by name, not hardcoded`() {
        // Beta.84 renamed the asset to
        // UniverseMusic_v1.17.0_beta84.apk; the hardcoded
        // .../UniverseMusic.apk download URL then 404s, so the
        // in-app update download always failed.
        assertEquals(
            "https://example/beta84",
            UpdateCheckLogic.pickApkDownloadUrl(
                listOf(
                    "SHA256SUMS.txt" to "https://example/sha",
                    "UniverseMusic_v1.17.0_beta84.apk" to
                        "https://example/beta84",
                )
            )
        )
        // Stable carries the store flavor too; never pick it.
        assertEquals(
            "https://example/stable",
            UpdateCheckLogic.pickApkDownloadUrl(
                listOf(
                    "UniverseMusic_v1.17.0-store.apk" to
                        "https://example/store",
                    "UniverseMusic_v1.17.0.apk" to
                        "https://example/stable",
                )
            )
        )
        // Old naming still works; no APK means no URL.
        assertEquals(
            "https://example/old",
            UpdateCheckLogic.pickApkDownloadUrl(
                listOf("UniverseMusic.apk" to "https://example/old")
            )
        )
        assertNull(
            UpdateCheckLogic.pickApkDownloadUrl(
                listOf("SHA256SUMS.txt" to "https://example/sha")
            )
        )
    }
}
