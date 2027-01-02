package vn.lobie.universemusic.audio

import vn.lobie.universemusic.core.Constants
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Single place that turns the percent volume, the audio-balancing
 * toggle and the fixed dB offset into the two outputs the player
 * actually has: ExoPlayer's volume (0..1) and the LoudnessEnhancer
 * target gain in millibels.
 *
 * The dB offset is applied exactly once: a positive offset goes to
 * the enhancer (player volume cannot exceed 1), a negative offset
 * attenuates the player volume (enhancer gain is not relied on for
 * attenuation). Previously the offset was multiplied into the
 * player volume AND set as enhancer gain at or below 100% (so
 * +12 dB became up to +24 dB and -12 dB became -24 dB), was
 * dropped entirely above 100% where the boost branch ignored it,
 * and half of it stayed applied after balancing was turned off.
 */
object VolumeLogic {

    data class Output(val baseVolume: Float, val enhancerGainMb: Int)

    fun compute(
        volumePercent: Int,
        normalizeAudio: Boolean,
        volumeDb: Int,
        // Per-track loudness from YouTube (loudnessDb): positive =
        // track mastered louder than reference. Balancing applies
        // the inverse so loud and quiet tracks land together.
        trackLoudnessDb: Float = 0f
    ): Output {
        val percent = volumePercent.coerceIn(
            Constants.Player.Volume.MIN_PERCENT,
            Constants.Player.Volume.MAX_PERCENT
        )
        val trackGainDb = if (normalizeAudio) {
            (-trackLoudnessDb).coerceIn(-12f, 12f)
        } else {
            0f
        }
        val effectiveDb = if (normalizeAudio) {
            volumeDb.coerceIn(-12, 12) + trackGainDb
        } else {
            0f
        }
        val basePercent = min(percent, Constants.Player.Volume.BOOST_THRESHOLD)
        val attenuation = if (effectiveDb < 0) {
            10.0.pow(effectiveDb / 20.0).toFloat()
        } else {
            1f
        }
        val baseVolume = (basePercent / 100f * attenuation)
            .coerceIn(0f, 1f)
        val boostGainMb = max(
            0,
            percent - Constants.Player.Volume.BOOST_THRESHOLD
        ) * 10
        val enhancerGainMb = boostGainMb + (max(0f, effectiveDb) * 100).toInt()
        return Output(baseVolume, enhancerGainMb)
    }
}
