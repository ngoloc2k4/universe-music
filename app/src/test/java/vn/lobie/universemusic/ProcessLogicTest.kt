package vn.lobie.universemusic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.core.ProcessLogic

class ProcessLogicTest {

    private val pkg = "vn.lobie.universemusic"

    @Test
    fun `error activity process is recognised`() {
        assertTrue(ProcessLogic.isErrorProcess("$pkg:error_activity", pkg))
    }

    @Test
    fun `main process is not the error process`() {
        assertFalse(ProcessLogic.isErrorProcess(pkg, pkg))
    }

    @Test
    fun `unknown process name falls back to normal init`() {
        assertFalse(ProcessLogic.isErrorProcess(null, pkg))
        assertFalse(ProcessLogic.isErrorProcess("", pkg))
    }

    @Test
    fun `another app error process does not match`() {
        assertFalse(
            ProcessLogic.isErrorProcess("com.example.other:error_activity", pkg)
        )
    }
}
