package io.groovebox.live.param

import kotlin.random.Random as KotlinRandom

/**
 * A param's value: a number fixed when the script runs, or one computed again on every beat,
 * such as an LFO's.
 */
sealed class Value {
    /** A number that stays as the script set it. */
    data class Fixed(val value: Number) : Value()

    /** A number computed on every beat while the jam plays. */
    data class Dynamic(val comp: Computable) : Value()
}

/**
 * A value that changes as the jam plays. punkt passed its player's whole state along; here the
 * beat is all there is, and knobs turned in the studio will reach a script some other way.
 */
fun interface Computable {
    /** The value at [beat], counted from the start of playing. */
    fun compute(beat: Double): Number
}

@JvmName("numbArrToValues") fun Array<out Pair<String, Number>>.toValues() = this.map { (k, v) -> k to Value.Fixed(v) }.toTypedArray()
@JvmName("compArrToValues") fun Array<out Pair<String, Computable>>.toValues() = this.map { (k, v) -> k to Value.Dynamic(v) }.toTypedArray()

/** The same number on every beat, for a computed param that does not move. */
class Const(val value: Number) : Computable {
    override fun compute(beat: Double) = value
}

/** A new number between [from] and [to] each time it is asked. */
class Random(val from: Number, val to: Number) : Computable {
    private val random = KotlinRandom(System.currentTimeMillis())
    override fun compute(beat: Double) = random.nextDouble(from.toDouble(), to.toDouble())
}
