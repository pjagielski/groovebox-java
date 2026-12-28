package io.groovebox.studio.mixer

import io.groovebox.model.MixGain
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/**
 * The scale of a pad's fader and of the meter under it, in decibels, so that a hand's breadth is as
 * much louder wherever it is and the level is read against the gain: from [FLOOR], below which there
 * is nothing, to the 6 dB over unity a track of the box can have.
 */
object LevelScale {
    const val FLOOR = -48.0
    const val TOP = 6.0
    /** Where unity stands. */
    val UNITY = position(1.0)

    /** Where [gain], or a level of it, stands from 0 to 1. */
    fun position(gain: Double): Double =
        if (gain <= 0) 0.0 else ((20 * log10(gain) - FLOOR) / (TOP - FLOOR)).coerceIn(0.0, 1.0)

    /** The gain at [position], as the script has it: two places, and no more than the engine takes. */
    fun written(position: Double): String {
        val gain = if (position <= 0) 0.0 else 10.0.pow((FLOOR + position.coerceAtMost(1.0) * (TOP - FLOOR)) / 20)
        return "%.2f".format(Locale.ROOT, minOf(gain, MOST))
    }

    /** [gain] as a mixer writes it: 1 is 0.0, a half −6.0, and none at all −∞. */
    fun decibels(gain: Double): String =
        if (gain <= 0) "−∞" else String.format(Locale.ROOT, "%.1f", 20 * log10(gain)).replace("-0.0", "0.0").replace('-', '−')

    /** The most a gain in a script can be with two places. */
    val MOST: Double = Math.floor(MixGain.MAX * 100.0) / 100
}
