package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.lobie.universemusic.audio.VolumeLogic
import kotlin.math.pow

class VolumeLogicTest {

    @Test
    fun `positive db offset is applied once via the enhancer`() {
        // Was: player volume multiplied by the dB factor AND the
        // enhancer set to the same dB, doubling the offset.
        val out = VolumeLogic.compute(100, normalizeAudio = true, volumeDb = 12)
        assertEquals(1f, out.baseVolume, 0.0001f)
        assertEquals(1200, out.enhancerGainMb)

        val half = VolumeLogic.compute(50, normalizeAudio = true, volumeDb = 6)
        assertEquals(0.5f, half.baseVolume, 0.0001f)
        assertEquals(600, half.enhancerGainMb)
    }

    @Test
    fun `negative db offset attenuates once via player volume`() {
        val out = VolumeLogic.compute(100, normalizeAudio = true, volumeDb = -12)
        assertEquals(
            10.0.pow(-12 / 20.0).toFloat(),
            out.baseVolume,
            0.0001f
        )
        assertEquals(0, out.enhancerGainMb)
    }

    @Test
    fun `db offset still applies above the boost threshold`() {
        // Was: the boost branch ignored volumeDb entirely.
        val out = VolumeLogic.compute(150, normalizeAudio = true, volumeDb = 6)
        assertEquals(1f, out.baseVolume, 0.0001f)
        assertEquals(500 + 600, out.enhancerGainMb)

        val quiet = VolumeLogic.compute(150, normalizeAudio = true, volumeDb = -6)
        assertEquals(
            10.0.pow(-6 / 20.0).toFloat(),
            quiet.baseVolume,
            0.0001f
        )
        assertEquals(500, quiet.enhancerGainMb)
    }

    @Test
    fun `balancing off removes the whole db offset`() {
        // Was: half the offset stayed in the player volume.
        val out = VolumeLogic.compute(80, normalizeAudio = false, volumeDb = -12)
        assertEquals(0.8f, out.baseVolume, 0.0001f)
        assertEquals(0, out.enhancerGainMb)

        val boosted = VolumeLogic.compute(200, normalizeAudio = false, volumeDb = 12)
        assertEquals(1f, boosted.baseVolume, 0.0001f)
        assertEquals(1000, boosted.enhancerGainMb)
    }

    @Test
    fun `inputs are clamped to their ranges`() {
        val out = VolumeLogic.compute(999, normalizeAudio = true, volumeDb = 99)
        assertEquals(1f, out.baseVolume, 0.0001f)
        assertEquals(1000 + 1200, out.enhancerGainMb)

        val zero = VolumeLogic.compute(-5, normalizeAudio = true, volumeDb = -99)
        assertEquals(0f, zero.baseVolume, 0.0001f)
        assertEquals(0, zero.enhancerGainMb)
    }
}
