package io.groovebox.live

import io.groovebox.live.fx.FX
import io.groovebox.live.fx.FXMap
import io.groovebox.live.param.Computable
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.LiveDsl

/**
 * The effects over the whole mix, all the tracks together, as the box's performance pads have them:
 *
 * ```
 * master {
 *     djf(LFO(0.2, 0.5, 8))
 *     dub(0.3)
 *     stutter(times = 4, at = 15)
 * }
 * ```
 *
 * An amount goes from 0 to 1, a number or one computed as the jam plays. The two repeats come round
 * with the loop: each has a beat it starts [at][stutter], counted from 0, and how many it lasts.
 */
@LiveDsl
class MasterBuilder internal constructor() {
    private var fxs = FXMap()

    /** Closes a low-pass from the middle, 0.5, down to 0, and opens a high-pass up to 1. In the middle it is off. */
    fun djf(cutoff: Number) = set("djf", "cutoff" to Value.Fixed(cutoff))
    fun djf(cutoff: Computable) = set("djf", "cutoff" to Value.Dynamic(cutoff))

    /** Echoes the mix from side to side, a dotted eighth apart; close to 1 it hardly dies away. */
    fun dub(amount: Number) = set("dub", "amount" to Value.Fixed(amount))
    fun dub(amount: Computable) = set("dub", "amount" to Value.Dynamic(amount))

    /** Plays the mix in fewer bits and fewer samples. */
    fun crush(amount: Number) = set("crush", "amount" to Value.Fixed(amount))
    fun crush(amount: Computable) = set("crush", "amount" to Value.Dynamic(amount))

    /** Drives the mix into distortion, no louder than it was. */
    fun dirty(amount: Number) = set("dirty", "amount" to Value.Fixed(amount))
    fun dirty(amount: Computable) = set("dirty", "amount" to Value.Dynamic(amount))

    /** Sings the mix through a vowel: a at 0, then e, i and o at the quarters between, and u at 1. */
    fun talkbox(vowel: Number) = set("talkbox", "vowel" to Value.Fixed(vowel))
    fun talkbox(vowel: Computable) = set("talkbox", "vowel" to Value.Dynamic(vowel))

    /** Repeats pieces of the mix by chance, [chance] of every eighth. */
    fun scatter(chance: Number) = set("scatter", "chance" to Value.Fixed(chance))
    fun scatter(chance: Computable) = set("scatter", "chance" to Value.Dynamic(chance))

    /**
     * Repeats the sound of the mix [times] to the beat, 1 to 16, from the beat [at] of the loop for
     * [length] beats, and up to the loop's end at most. With no [at] it is the last beats of the loop.
     */
    fun stutter(times: Number, at: Number? = null, length: Number = 1) = repeats("stutter", times, at, length)

    /**
     * Strikes the notes again [times] to the beat, down to 0.25 for a whole bar at once, where
     * [stutter] repeats their sound: what rang before it rings on.
     */
    fun beatRepeat(times: Number, at: Number? = null, length: Number = 1) = repeats("beatRepeat", times, at, length)

    private fun repeats(name: String, times: Number, at: Number?, length: Number) {
        val params = arrayOf("times" to Value.Fixed(times), "length" to Value.Fixed(length))
        if (at == null) set(name, *params) else set(name, *params, "at" to Value.Fixed(at))
    }

    private fun set(name: String, vararg params: Pair<String, Value>) {
        fxs = FXMap(fxs.fxMap + (name to FX(name, ParamMap(*params))))
    }

    internal fun toFXMap() = fxs
}
