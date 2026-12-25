package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
