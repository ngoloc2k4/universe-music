package vn.lobie.universemusic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.lobie.universemusic.core.managers.AutoMixGate

class AutoMixGateTest {

    @Test
    fun `no previous failure always attempts`() {
        assertTrue(AutoMixGate.shouldAttempt(nowMs = 1_000L, lastFailureAtMs = 0L))
    }

    @Test
    fun `failure inside cooldown blocks retry`() {
        assertFalse(
            AutoMixGate.shouldAttempt(
                nowMs = 1_000L + AutoMixGate.FAILURE_COOLDOWN_MS - 1,
                lastFailureAtMs = 1_000L,
            )
        )
    }

    @Test
    fun `failure at cooldown boundary retries`() {
        assertTrue(
            AutoMixGate.shouldAttempt(
                nowMs = 1_000L + AutoMixGate.FAILURE_COOLDOWN_MS,
                lastFailureAtMs = 1_000L,
            )
        )
    }
}
