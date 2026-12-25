package io.groovebox.live.param

/**
 * A number with a knob of its own in the studio: [name] tells it from the others, [value] is where it
 * stands and [range] how far it turns.
 *
 * ```
 * val bright = knob("bright", 800, 200..4000)
 * track("bass") { + line("0 3").over(chords).synth("tb303").params("cutoff" to bright) }
 * track("lead") { + line("7 5").over(chords).synth("pluck").params("cutoff" to bright * 2) }
 * ```
 *
 * Where it is a param of a synth or of an effect, or the gain of a track, a turn is heard at once.
 * Anywhere else, as for how long a note is, it is heard from the next loop on, once the hand lets go.
 * A range of whole numbers, `1..8`, gives whole ones.
 */
fun <T> knob(name: String, value: Number, range: ClosedRange<T>): KnobNumber where T : Number, T : Comparable<T> {
    val (min, max) = range.start.toDouble() to range.endInclusive.toDouble()
    require(name.isNotBlank()) { "A knob needs a name" }
    require(min < max) { "The knob $name turns from ${range.start} to ${range.endInclusive}, which is nowhere" }
    require(value.toDouble() in min..max) { "The knob $name stands at $value, which is not in ${range.start}..${range.endInclusive}" }
    return KnobNumber(name, value.toDouble(), min, max)
}

/**
 * What [knob] gives: a number that remembers which knob it came from, so the engine can turn it where
 * it went. The knob stands at [at], between [min] and [max], and the number is that taken [times]
 * and [plus] so much more, so `bright * 2` turns with the knob as well.
 */
data class KnobNumber(
    val name: String, val at: Double, val min: Double, val max: Double,
    private val times: Double = 1.0, private val plus: Double = 0.0,
) : Number() {
    /** The same number with its knob at [to]. */
    fun turned(to: Number) = copy(at = to.toDouble())

    operator fun times(by: Number) = copy(times = times * by.toDouble(), plus = plus * by.toDouble())
    operator fun div(by: Number) = copy(times = times / by.toDouble(), plus = plus / by.toDouble())
    operator fun plus(more: Number) = copy(plus = plus + more.toDouble())
    operator fun minus(less: Number) = copy(plus = plus - less.toDouble())
    operator fun unaryMinus() = times(-1)

    override fun toDouble() = at * times + plus
    override fun toFloat() = toDouble().toFloat()
    override fun toLong() = toDouble().toLong()
    override fun toInt() = toDouble().toInt()
    override fun toShort() = toInt().toShort()
    override fun toByte() = toInt().toByte()

    override fun toString() = toDouble().toString()
}

operator fun Number.times(knob: KnobNumber) = knob * this
operator fun Number.plus(knob: KnobNumber) = knob + this
operator fun Number.minus(knob: KnobNumber) = -knob + this
