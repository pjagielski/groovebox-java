package io.groovebox.live.pattern

import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.WithFX
import io.groovebox.live.fx.emptyFXMap
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.param.WithParams
import io.groovebox.live.param.emptyParamMap
import io.groovebox.live.source.Written

/**
 * A pitch that may change from bar to bar: the first value in the first bar, and round again. In a
 * bar whose value is null the note rests.
 */
data class TimeVarMidiNote(override val values: List<Int?>) : TimeVar<Int?> {
    constructor(vararg values: Int) : this(values.toList())

    init {
        require(values.any { it != null }) { "A note needs a pitch in one bar at least" }
    }

    fun low(): TimeVarMidiNote = this.copy(values = values.map { it?.minus(12) })
    fun high(): TimeVarMidiNote = this.copy(values = values.map { it?.plus(12) })

    /** The first pitch it plays, past any bars it rests in. */
    fun first(): Int = values.firstNotNullOf { it }
}

/** Values taken in turn, one for each bar. */
interface TimeVar<T> {
    val values: List<T>
    fun compute(bar: Int) = values[bar % values.size]
}

/** Something played at a beat of the loop, for a number of beats. */
interface Note {
    val beat: Double
    val duration: Double
    val midinote: TimeVarMidiNote?
    val amp: Float
    val track: Int?

    /** Where the script writes the note, for the editor to light up as it sounds. */
    val written: Written

    /** The same note, written at [written]. */
    fun writtenAt(written: Written): Note
}

/** A note for a synth by name, with its params and effects. */
data class Synth(
    override val beat: Double, override val duration: Double, val name: String, override val midinote: TimeVarMidiNote,
    override val amp: Float = 1.0f, override val params: ParamMap = emptyParamMap(), override val fxs: FXMap = emptyFXMap(),
    override val track: Int? = null, override val written: Written = Written.NOWHERE
) : Note, WithFX<Synth>, WithParams<Synth> {

    override fun writtenAt(written: Written) = copy(written = written)

    override fun addFx(name: String, vararg params: Pair<String, Value>) = copy(fxs = fxs.withFX(name, *params))
    override fun addParams(vararg params: Pair<String, Value>) = copy(params = this.params.withParams(*params))
}

/** A one-shot sound by name: a drum voice or a sample. */
data class Sample(
    override val beat: Double, override val duration: Double, val name: String,
    override val amp: Float = 1.0f, override val midinote: TimeVarMidiNote? = null,
    override val fxs: FXMap = emptyFXMap(), override val track: Int? = null, override val written: Written = Written.NOWHERE
) : Note, WithFX<Sample> {

    override fun writtenAt(written: Written) = copy(written = written)

    override fun addFx(name: String, vararg params: Pair<String, Value>) = copy(fxs = fxs.withFX(name, *params))
}

/** A loop by name, played for [beats] from [startBeat] of it. */
data class Loop(
    override val beat: Double, val name: String,
    val beats: Float, val startBeat: Float = 0.0f,
    override val amp: Float = 1.0f, override val duration: Double = beats.toDouble(), override val midinote: TimeVarMidiNote? = null,
    override val fxs: FXMap = emptyFXMap(), override val track: Int? = null, override val written: Written = Written.NOWHERE
) : Note, WithFX<Loop> {
    override fun writtenAt(written: Written) = copy(written = written)
    constructor(beat: Double, name: String, beats: Number, startBeat: Number = 0.0, amp: Number = 1.0f)
            : this(beat, name, beats.toFloat(), startBeat.toFloat(), amp.toFloat())

    override fun addFx(name: String, vararg params: Pair<String, Value>) = copy(fxs = fxs.withFX(name, *params))

    fun startBeat(startBeat: Number) = copy(startBeat = startBeat.toFloat())
}

/** The pitch a note plays in [bar], or null for one with no pitch, or that rests there. */
fun Note.computeForBar(bar: Int) = this.midinote?.compute(bar)
