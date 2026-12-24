package vn.lobie.universemusic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.ui.screens.home.HomeShelfLoadGate

class HomeShelfLoadGateTest {
    @Test
    fun `only the newest load is current`() {
        val gate = HomeShelfLoadGate()
        val first = gate.begin()
        assertTrue(gate.isCurrent(first))
        val second = gate.begin()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }
}
