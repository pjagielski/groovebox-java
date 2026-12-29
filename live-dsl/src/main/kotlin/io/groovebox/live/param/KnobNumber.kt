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
 * A number that remembers the knobs it came from. A calculation with constants needs only
 * a factor and an offset. With another knob we keep both sides so either one can still turn.
 * [name], [at], [min] and [max] describe the first knob in the expression.
 */
@ConsistentCopyVisibility
data class KnobNumber private constructor(
    val name: String, val at: Double, val min: Double, val max: Double,
    private val times: Double, private val plus: Double, private val calculation: Calculation?,
) : Number() {
    constructor(name: String, at: Double, min: Double, max: Double, times: Double = 1.0, plus: Double = 0.0) :
        this(name, at, min, max, times, plus, null)

    private enum class Op { TIMES, DIV, PLUS, MINUS }

    private data class Calculation(val left: KnobNumber, val op: Op, val right: KnobNumber) {
        fun value(): Double = when (op) {
            Op.TIMES -> left.toDouble() * right.toDouble()
            Op.DIV -> left.toDouble() / right.toDouble()
            Op.PLUS -> left.toDouble() + right.toDouble()
            Op.MINUS -> left.toDouble() - right.toDouble()
        }
    }

    /** The same number with its first knob at [to]. */
    fun turned(to: Number) = turned(name, to)

    /** Keeps the script's original copy arguments and the calculation behind the number. */
    fun copy(
        name: String = this.name, at: Double = this.at, min: Double = this.min, max: Double = this.max,
        times: Double = this.times, plus: Double = this.plus,
    ): KnobNumber {
        val result = KnobNumber(name, at, min, max, times, plus, calculation)
        if (calculation == null || (name == this.name && at == this.at && min == this.min && max == this.max)) return result
        return result.copy(calculation = calculation.updated(this.name, at, result))
    }

    /** Turns every occurrence of [name], leaving the other knobs where they were. */
    fun turned(name: String, to: Number): KnobNumber = updated(name, to.toDouble(), null)

    private fun updated(target: String, to: Double, settings: KnobNumber?): KnobNumber {
        val expression = calculation?.updated(target, to, settings)
        if (name != target) return copy(calculation = expression)
        val knob = settings ?: this
        return KnobNumber(knob.name, to, knob.min, knob.max, times, plus, expression)
    }

    private fun Calculation.updated(target: String, to: Double, settings: KnobNumber?) =
        copy(left = left.updated(target, to, settings), right = right.updated(target, to, settings))

    internal fun knobs(): List<KnobNumber> {
        val calc = calculation ?: return listOf(this)
        // Keep conflicting definitions for the jam to report, even when they share a name.
        return (calc.left.knobs() + calc.right.knobs()).distinctBy { listOf(it.name, it.at, it.min, it.max) }
    }

    private fun combine(op: Op, other: KnobNumber) =
        copy(times = 1.0, plus = 0.0, calculation = Calculation(this, op, other))

    operator fun times(by: Number) = if (by is KnobNumber) combine(Op.TIMES, by)
        else copy(times = times * by.toDouble(), plus = plus * by.toDouble())
    operator fun div(by: Number) = if (by is KnobNumber) combine(Op.DIV, by)
        else copy(times = times / by.toDouble(), plus = plus / by.toDouble())
    operator fun plus(more: Number) = if (more is KnobNumber) combine(Op.PLUS, more)
        else copy(plus = plus + more.toDouble())
    operator fun minus(less: Number) = if (less is KnobNumber) combine(Op.MINUS, less)
        else copy(plus = plus - less.toDouble())
    operator fun unaryMinus() = times(-1)

    override fun toDouble() = (calculation?.value() ?: at) * times + plus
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
