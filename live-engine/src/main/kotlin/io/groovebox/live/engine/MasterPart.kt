package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.Fill
import io.groovebox.audio.Fills
import io.groovebox.live.LiveJam
import io.groovebox.live.fx.FXMap
import io.groovebox.live.param.Value

/**
 * Where the effects over the whole mix stand, each from 0 to 1 or [OFF]: what a script's `master { }`
 * makes of them at one beat, and what [set] turns on a session.
 */
data class MasterSettings(
    val filter: Double = OFF,
    val dub: Double = OFF,
    val crush: Double = OFF,
    val dirty: Double = OFF,
    val talkbox: Double = OFF,
    /** The chance of a scattered repeat, 0 for none. */
    val scatter: Double = 0.0,
) {
    /** Turns the effects of [session] to where they stand here. */
    fun set(session: AudioEngine.LiveSession) {
        val pads = session.performance()
        pads.filter(filter)
        pads.dub(dub)
        pads.crush(crush)
        pads.dirty(dirty)
        pads.talkbox(talkbox)
        session.scatter(scatter)
    }

    /** What is left on when the jam stops: all that shapes the last notes, and nothing that feeds on them. */
    fun stopped() = copy(dub = OFF, scatter = 0.0)

    companion object {
        /** An effect that is off, which is not the same as one turned all the way down. */
        const val OFF = -1.0
    }
}

/**
 * The effects over the whole mix as a jam's `master { }` has them. Those that stand somewhere are
 * worked out for a beat by [at]; the repeats, which have to start on their beat to the frame, are
 * the engine's to play, and are handed to it as [fills]. A knob turned puts others in the same
 * [fills], so they are heard in the loop under way.
 */
internal class MasterPart(jam: LiveJam, val fills: Fills = Fills()) {
    private val fxs: FXMap = jam.master

    /** Whether an effect moves as the jam plays. */
    val moves: Boolean = fxs.values.any { fx -> fx.params.values.any { it is Value.Dynamic } }

    init {
        fills.set(listOfNotNull(fill("stutter", Fill.Kind.STUTTER, 1.0, jam), fill("beatRepeat", Fill.Kind.BEAT_REPEAT, Fill.FEWEST_TIMES, jam)))
    }

    /** Where the effects stand at [beat], counted from the start of playing. */
    fun at(beat: Double) = MasterSettings(
        // off is off, and not a filter open all the way
        filter = amount("djf", "cutoff", beat)?.takeIf { it != LiveEngine.FILTER_OFF } ?: MasterSettings.OFF,
        dub = turnedUp("dub", "amount", beat),
        crush = turnedUp("crush", "amount", beat),
        dirty = turnedUp("dirty", "amount", beat),
        // its nothing is a vowel as good as any
        talkbox = amount("talkbox", "vowel", beat) ?: MasterSettings.OFF,
        scatter = amount("scatter", "chance", beat) ?: 0.0,
    )

    /** Whether the effect called [name], which stands still, is heard. */
    fun on(name: String): Boolean = at(0.0).let { now ->
        when (name) {
            "djf" -> now.filter
            "dub" -> now.dub
            "crush" -> now.crush
            "dirty" -> now.dirty
            "talkbox" -> now.talkbox
            else -> if (now.scatter > 0) now.scatter else MasterSettings.OFF
        } != MasterSettings.OFF
    }

    // the bottom of a pad is an effect that is heard, and 0 in a script is none of it
    private fun turnedUp(name: String, param: String, beat: Double) =
        amount(name, param, beat)?.takeIf { it > 0 } ?: MasterSettings.OFF

    private fun amount(name: String, param: String, beat: Double): Double? = when (val value = fxs[name]?.params?.get(param)) {
        null -> null
        is Value.Fixed -> value.value.toDouble()
        is Value.Dynamic -> value.comp.compute(beat).toDouble()
    }?.also { require(!it.isNaN()) { "The $param of the master's $name is no number at beat $beat" } }?.coerceIn(0.0, 1.0)

    private fun fill(name: String, kind: Fill.Kind, fewest: Double, jam: LiveJam): Fill? {
        val loop = jam.lengthBeats
        fun number(param: String) = amountOf(name, param)
        val times = number("times") ?: return null
        val length = (number("length") ?: 1.0).coerceIn(0.0, loop)
        val at = (number("at") ?: (loop - length)).coerceAtLeast(0.0)
        // a beat the loop does not have is one that never comes, as a note there is one never played
        if (at >= loop || length == 0.0) return null
        return Fill(kind, times.coerceIn(fewest, Fill.MOST_TIMES), at, length, loop)
    }

    private fun amountOf(name: String, param: String): Double? = (fxs[name]?.params?.get(param) as? Value.Fixed)?.value?.toDouble()
}

/** An effect over the whole mix as it is heard in a loop: [name], from beat [at] for [length] beats. */
data class MasterSpan(val name: String, val at: Double, val length: Double) {
    companion object {
        /**
         * The effects of [jam]'s `master { }` that are on, in the script's order: a repeat for its beats,
         * any other for the whole loop, as does one that moves, though it may pass through nothing.
         */
        fun of(jam: LiveJam): List<MasterSpan> {
            val master = MasterPart(jam)
            val fills = master.fills.now().associateBy { if (it.kind() == Fill.Kind.STUTTER) "stutter" else "beatRepeat" }
            return jam.master.mapNotNull { (name, fx) ->
                val fill = fills[name]
                when {
                    fill != null -> MasterSpan(name, fill.at(), minOf(fill.length(), jam.lengthBeats - fill.at()))
                    name == "stutter" || name == "beatRepeat" -> null
                    fx.params.values.any { it is Value.Dynamic } || master.on(name) -> MasterSpan(name, 0.0, jam.lengthBeats)
                    else -> null
                }
            }
        }
    }
}
