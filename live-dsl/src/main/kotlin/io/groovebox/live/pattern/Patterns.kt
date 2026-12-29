package io.groovebox.live.pattern

import io.groovebox.live.source.PatternFailed
import io.groovebox.live.source.Place
import io.groovebox.live.source.ScriptRun
import io.groovebox.live.source.ScriptSource
import io.groovebox.live.source.Written

/**
 * One step of a phrase: when it starts, how long it lasts and the pitch it plays. A phrase is a
 * sequence of steps, made from durations, and becomes notes once it is given a sound.
 */
data class Step(
    val beat: Double,
    val dur: Double,
    val midinote: TimeVarMidiNote = TimeVarMidiNote(0),
    /** Where the script writes the step, which its note is written at too. */
    val written: Written = Written.NOWHERE
) {
    fun toSample(name: String, amp: Float = 1.0f, track: Int? = null) =
        Sample(beat, dur, name, amp, track = track, written = written)

    fun toSynth(name: String, amp: Float = 1.0f, track: Int? = null) =
        Synth(beat, dur, name, midinote, amp, track = track, written = written)

    fun toLoop(name: String, beats: Float, startBeat: Float = 0.0f, amp: Float = 1.0f, track: Int? = null) =
        Loop(beat, name, beats, startBeat, amp = amp, track = track, written = written)

    /** The step an octave down, for [every]. */
    fun low() = copy(midinote = midinote.low())

    /** The step an octave up, for [every]. */
    fun high() = copy(midinote = midinote.high())

    /** No step at all: [every] and [all] leave out the steps a function turns into null. */
    fun rest(): Step? = null
}

typealias StepSequence = Sequence<Step>
typealias NoteSequence = Sequence<Note>

/** The numbers from the start to the end of the range, [step] apart. */
infix fun ClosedRange<Double>.step(step: Double): Iterable<Double> {
    require(start.isFinite())
    require(endInclusive.isFinite())
    require(step > 0.0) { "Step must be positive, was: $step." }
    val sequence = generateSequence(start) { previous ->
        ScriptRun.check()
        if (previous == Double.POSITIVE_INFINITY) return@generateSequence null
        val next = previous + step
        if (next > endInclusive) null else next
    }
    return sequence.asIterable()
}

/**
 * Steps from durations: each starts where the one before it ended, the first [at] the given beat.
 * A null duration ends the phrase, as a sequence of durations has no other way to.
 */
fun Sequence<Number?>.phrase(at: Double = 0.0): StepSequence = sequence {
    var current = at
    for ((length, written) in placed()) {
        val dur = length?.toDouble() ?: break
        yield(Step(current, dur, written = written))
        current += dur
    }
}

fun Sequence<Number?>.sample(smp: String, at: Double = 0.0, amp: Number = 1.0f, track: Int? = null) =
    this.phrase(at).sample(smp, amp.toFloat(), track)

fun Sequence<Number?>.loop(name: String, beats: Number, startBeat: Number = 0.0f, at: Double = 0.0, amp: Number = 1.0f, track: Int? = null) =
    this.phrase(at).loop(name, beats, startBeat, amp.toFloat(), track)

fun StepSequence.synth(name: String, amp: Number = 1.0f, track: Int? = null) =
    this.map { it.toSynth(name, amp.toFloat(), track) }

fun StepSequence.sample(name: String, amp: Number = 1.0f, track: Int? = null) =
    this.map { it.toSample(name, amp.toFloat(), track) }

fun StepSequence.loop(name: String, beats: Number, startBeat: Number = 0.0f, amp: Float = 1.0f, track: Int? = null) =
    this.map { it.toLoop(name, beats.toFloat(), startBeat.toFloat(), amp, track) }

/** The notes that start before [beats]: an endless pattern cut to the length of the loop. */
fun <T : Note> Sequence<T>.beats(beats: Number): List<T> {
    val end = beats.toDouble()
    val notes = ScopedValue.where(loopEnd, end).call<List<T>, Throwable> {
        takeWhile { it.beat < end }.take(MOST_NOTES + 1).toList()
    }
    // steps of no length never reach the end of the loop, and would be collected until the memory is full
    check(notes.size <= MOST_NOTES) { "A pattern has more than $MOST_NOTES notes in $beats beats: do its steps have a length?" }
    return notes
}

// far more than could be told apart, or played, in a loop of any length
private const val MOST_NOTES = 100_000

// Only beats knows how far to play. Make that end available while it pulls the sequence,
// so a rest can end the loop even when no more notes will reach beats.
private val loopEnd = ScopedValue.newInstance<Double>()

/** A rest has a beat but no note. Only check rests here, as a later step can move a note. */
internal class Rests {
    private val end = loopEnd.orElse(Double.POSITIVE_INFINITY)
    private var latest = Double.NEGATIVE_INFINITY
    private var stalled = 0

    fun endLoop(at: Double): Boolean {
        if (at > latest) {
            latest = at
            stalled = 0
        }
        check(++stalled <= MOST_NOTES) { "A pattern has more than $MOST_NOTES rests without advancing the beat" }
        return at >= end
    }
}

private fun <T> Sequence<T>.change(func: (Int, T) -> T?): Sequence<T> = sequence {
    val rests = Rests()
    for ((index, value) in this@change.withIndex()) {
        val changed = func(index, value)
        when {
            changed != null -> yield(changed)
            value is Step && rests.endLoop(value.beat) -> break
            value is Note && rests.endLoop(value.beat) -> break
        }
    }
}

/** The values of [range] over and over, without end. */
fun <T : Any> cycle(range: Iterable<T>): Sequence<T> = fromTheTop {
    var iter = range.iterator()
    generateSequence {
        ScriptRun.check()
        if (!iter.hasNext()) {
            iter = range.iterator()
        }
        iter.next()
    }
}

/** A single step at beat [t]. */
fun at(t: Number, dur: Number = 1.0): StepSequence = sequenceOf(Step(beat = t.toDouble(), dur = dur.toDouble()))

/** The values [xs] over and over, without end. */
fun <T : Any> cycle(vararg xs: T): Sequence<T> = writtenOver("cycle", xs.toList())

/** The one value [x] over and over, without end: `repeat(1)` is a step on every beat. */
fun <T : Any> repeat(x: T): Sequence<T> = writtenOver("repeat", listOf(x))

/** The first [n] values, as a list. */
fun <T : Any> Sequence<T>.times(n: Int) = this.take(n).toList()

/**
 * Every [step]th value, counted from [from], through [func]; a value it makes null is left out,
 * which is how a phrase gets rests.
 */
fun <T> Sequence<T>.every(step: Int, func: (T) -> T?, from: Int = 0): Sequence<T> =
    change { index, t ->
        when {
            index < from -> t
            (index - from) % step == 0 -> func(t)
            else -> t
        }
    }

/** The values whose place within each group of [step] is in [range], through [func]. */
fun <T> Sequence<T>.every(step: Int, func: (T) -> T?, range: IntRange): Sequence<T> =
    change { index, t ->
        when {
            range.contains(index % step) -> func(t)
            else -> t
        }
    }

/** Every value from [from] on, through [func]. */
fun <T> Sequence<T>.all(func: (T) -> T?, from: Int = 0): Sequence<T> =
    change { index, t -> if (index < from) t else func(t) }

/** The values whose index is in [range], through [func]. */
fun <T> Sequence<T>.all(func: (T) -> T?, range: IntRange): Sequence<T> =
    change { index, t -> if (index in range) func(t) else t }

/**
 * Keeps a script's builders to the scope they belong to: inside a `track { }` block, `track` and
 * `bpm` of the jam around it are not reachable by accident.
 */
@DslMarker
annotation class LiveDsl

/**
 * Collects patterns with unary plus and cuts each to [beats]. The notes come out in the order they
 * play, and at the same beat from the lowest pitch up, so a pattern reads the same each time.
 *
 * [beats] may change until the notes are built: patterns are endless sequences and are cut only
 * then, so a script may say `beats = 8` anywhere before it ends.
 */
@LiveDsl
open class PatternBuilder(var beats: Number) {

    private class Pattern(val notes: Sequence<Note>, val line: Place?)

    private val sequences = mutableListOf<Pattern>()

    operator fun Sequence<Note>.unaryPlus() = add(this)

    operator fun List<Sequence<Note>>.unaryPlus() {
        this.forEach { add(it) }
    }

    /** One note, written out by hand. */
    operator fun Note.unaryPlus() = add(sequenceOf(this))

    /** Notes written out by hand, or built elsewhere with [patterns]. */
    operator fun Iterable<Note>.unaryPlus() {
        // A collection can be in any order. An endless iterable still needs the first note
        // beyond the loop to tell us where to stop.
        val notes = asSequence()
        add(if (this is Collection<*>) notes.filter { it.beat < beats.toDouble() } else notes)
    }

    // A note knows the words of a pattern it came from. One that came from plain Kotlin knows none,
    // and one written in another statement, as a pad's chords are, is lit far from its track: both
    // are written at the line of the plus as well, so whatever sounds is seen where it is played.
    private fun add(notes: Sequence<Note>) {
        val statement = ScriptSource.current()?.statement()
        val written = if (statement == null) notes else notes.map { note ->
            if (note.written.places.any { it in statement }) note else note.writtenAt(note.written + statement.line)
        }
        sequences += Pattern(written, statement?.line)
    }

    fun build() = sequences
        .flatMap(::notes)
        .sortedWith(compareBy(Note::beat, { it.midinote?.first() ?: 0 }))

    // the notes are made only now, when the script is past the line that would say what went wrong
    private fun notes(pattern: Pattern): List<Note> = try {
        pattern.notes.beats(beats)
    } catch (e: Throwable) {
        throw if (pattern.line == null || e is PatternFailed) e else PatternFailed(pattern.line, e)
    }
}

/** The notes of the patterns in [body], [beats] long. */
fun patterns(beats: Number, body: PatternBuilder.() -> Unit): List<Note> {
    val builder = PatternBuilder(beats)
    body.invoke(builder)
    return builder.build()
}
