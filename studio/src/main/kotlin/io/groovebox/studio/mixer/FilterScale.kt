package io.groovebox.studio.mixer

import io.groovebox.audio.PerformanceFx
import io.groovebox.live.engine.LiveEngine
import io.groovebox.ui.MasterFilter
import java.util.Locale
import kotlin.math.abs

/**
 * What the positions of the master filter are, from 0 to 1 as the engine has them: a low-pass that
 * closes to the left of the middle, a high-pass that opens to the right, and in the middle nothing.
 */
object FilterScale {
    const val OFF = LiveEngine.FILTER_OFF

    /** Where the switch puts it, a low-pass at 600 Hz as the box's engine page has it. */
    val SWITCHED_ON = PerformanceFx.lowPassPosition(600.0)

    // so the hand finds the middle, where a hair to either side would still colour the sound
    private const val CATCH = 0.02

    /** [position] within the scale, and right in the middle when it is near. */
    fun caught(position: Double): Double = if (abs(position - OFF) < CATCH) OFF else position.coerceIn(0.0, 1.0)

    /** "off", "LP 600 Hz" or "HP 1.2 kHz". */
    fun tells(position: Double): String {
        if (position == OFF) return "off"
        val hz = PerformanceFx.cutoffHz(position)
        val cutoff = if (hz < 999.5) "%.0f Hz".format(Locale.ROOT, hz) else "%.1f kHz".format(Locale.ROOT, hz / 1000)
        return (if (position < OFF) "LP " else "HP ") + cutoff
    }
}

/** The filter of [engine] as the engine page switches it: it is the script's, so [turn] is to change it there. */
class EngineFilter(private val engine: LiveEngine, private val turn: (Double) -> Unit) : MasterFilter {
    override fun position() = engine.filter

    override fun toggle() = turn(if (engine.filter == FilterScale.OFF) FilterScale.SWITCHED_ON else FilterScale.OFF)

    override fun tells() = "Toggle a 600 Hz low-pass over everything, in the script's master { }. The filter pad turns it"
}
