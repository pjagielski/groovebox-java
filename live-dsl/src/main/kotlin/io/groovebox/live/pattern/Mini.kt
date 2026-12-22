package io.groovebox.live.pattern

import io.groovebox.live.source.ScriptSource
import io.groovebox.live.source.Written
import io.groovebox.livecode.LiveCode
import io.groovebox.livecode.LiveCodeException
import io.groovebox.livecode.MiniNotation
import io.groovebox.model.Drum
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** A word of a pattern where it falls in the loop: its beat, its length, and where it is written. */
internal data class Word(val beat: Double, val dur: Double, val value: String, val written: Written)

/**
 * A pattern in the box's own mini-notation ([MiniNotation]), a bar to a row: `"bd ~ sd ~"` is the
 * same bar over and over, and a string of several lines plays them in turn, round and round, so a
 * phrase stands in the script as it does on paper, bars down and steps across. Bars short enough
 * share a line, with a bar line between them: `"0@6 3@10 | ~@14 0@2"`.
 *
 * It is read when the script says it rather than when it plays, while the script can still be
 * asked where the string is.
 */
internal class Mini private constructor(private val rows: List<MiniNotation>, private val literal: Int?) {
    /** How many bars it is before it comes round. */
    val size get() = rows.size

    /** Every word of it, checked. */
    fun values(): List<String> = rows.flatMap { row -> row.events().map { it.value() } }

    /** Its words over and over, each row lasting [beats]; none at all if it is all rests. */
    fun words(beats: Double): Sequence<Word> {
        require(beats > 0) { "A bar of $beats beats has no room for a pattern" }
        if (rows.all { it.events().isEmpty() }) return emptySequence()
        return generateSequence(0) { it + 1 }.flatMap { bar ->
            rows[bar % size].events().asSequence().map { event ->
                Word(bar * beats + event.start() * beats, event.duration() * beats, event.value(), written(event))
            }
        }
    }

    /** The word sounding at [beat], or null in a rest. */
    fun at(beat: Double, beats: Double): Word? {
        val bar = floor(beat / beats + EPSILON).toInt()
        val within = (beat / beats - bar).coerceAtLeast(0.0)
        val event = rows[Math.floorMod(bar, size)].events()
            .firstOrNull { within >= it.start() - EPSILON && within < it.start() + it.duration() - EPSILON } ?: return null
        return Word(bar * beats + event.start() * beats, event.duration() * beats, event.value(), written(event))
    }

    private fun written(event: MiniNotation.Event) = Written.word(literal, event.at(), event.value().length)

    companion object {
        private const val EPSILON = 1e-9

        /** The pattern [text] writes; a mistake in it fails with the row it is in. */
        fun parse(text: String): Mini {
            val rows = mutableListOf<MiniNotation>()
            var at = 0
            for (row in bars(text)) {
                if (row.isNotBlank()) {
                    try {
                        rows += MiniNotation.parse(row, at)
                    } catch (mistake: LiveCodeException) {
                        throw IllegalArgumentException("In the pattern \"${row.trim()}\": ${mistake.message}", mistake)
                    }
                }
                at += row.length + 1
            }
            require(rows.isNotEmpty()) { "A pattern needs a step at least, or ~ for a rest" }
            return Mini(rows, ScriptSource.current()?.literal(text))
        }

        // a bar line may open and close a line too, but between two of them there is a bar to write
        private fun bars(text: String): List<String> = text.split('\n').flatMap { line ->
            val bars = line.split('|')
            require(bars.drop(1).dropLast(1).none { it.isBlank() }) {
                "In the pattern \"${line.trim()}\": a bar is empty, and one of rest is written ~"
            }
            bars
        }

        /** The pattern of numbers [text] writes, such as levels. */
        fun numbers(text: String): Mini = parse(text).also { mini ->
            val wrong = mini.values().firstOrNull { it.toDoubleOrNull() == null }
            require(wrong == null) { "In the pattern \"${text.trim()}\": \"$wrong\" is not a number" }
        }
    }
}

// the box's short names for its drums, as its own live code has them
private val shortNames = DrumVoice.entries.associateBy { LiveCode.soundName(Drum.valueOf(it.name)) }

/**
 * Drums from a pattern, each row a bar of [beats]: `s("bd ~ sd ~")`, `s("hh*16")`, `s("bd(3,8)")`,
 * `s("bd@3 bd@3 bd@2")`.
 * The drums have the box's short names, `bd`, `sd`, `hh`, `oh`, `cp` and `fbd`, and any other word is
 * a voice's long name or a sample's.
 *
 * ```
 * + s("bd*4")
 * + s("hh*16").amp("[0.5 0.25]*8")
 * ```
 */
fun s(pattern: String, beats: Number = 4): Sequence<Sample> = Mini.parse(pattern).words(beats.toDouble()).map { word ->
    Sample(word.beat, word.dur, shortNames[word.value]?.id ?: word.value, written = word.written)
}

/** The level of each note from a pattern of numbers, each row a bar of [beats]; in a rest a note is silent. */
@JvmName("seqSynthAmpMini") fun Sequence<Synth>.amp(pattern: String, beats: Number = 4): Sequence<Synth> {
    val levels = Mini.numbers(pattern)
    return this.map { note ->
        val level = levels.at(note.beat, beats.toDouble())
        note.copy(amp = level.amp(), written = note.written + level.written())
    }
}

@JvmName("seqSampleAmpMini") fun Sequence<Sample>.amp(pattern: String, beats: Number = 4): Sequence<Sample> {
    val levels = Mini.numbers(pattern)
    return this.map { note ->
        val level = levels.at(note.beat, beats.toDouble())
        note.copy(amp = level.amp(), written = note.written + level.written())
    }
}

private fun Word?.amp() = this?.value?.toFloat() ?: 0f
private fun Word?.written() = this?.written ?: Written.NOWHERE

/** Every step held for [beats], whatever the pattern's own steps last. */
fun StepSequence.length(beats: Number): StepSequence = this.map { it.copy(dur = beats.toDouble()) }

/** Each step held for the next of [beats], whatever the pattern's own steps last. */
fun StepSequence.length(beats: Sequence<Number>): StepSequence =
    this.zip(beats) { step, length -> step.copy(dur = length.toDouble()) }

/** The length of each step from a pattern of numbers, each row a bar of [beats]; in a rest a step keeps its own. */
fun StepSequence.length(pattern: String, beats: Number = 4): StepSequence {
    val lengths = Mini.numbers(pattern)
    return this.map { step -> step.copy(dur = lengths.at(step.beat, beats.toDouble())?.value?.toDouble() ?: step.dur) }
}

/** The steps between the beats of a grid of [step] played [late], in beats: a little of it is a swing. */
fun StepSequence.swing(late: Number, step: Number = 0.25): StepSequence =
    this.map { if (offBeat(it.beat, step.toDouble())) it.copy(beat = it.beat + late.toDouble()) else it }

@JvmName("seqSampleSwing") fun Sequence<Sample>.swing(late: Number, step: Number = 0.25): Sequence<Sample> =
    this.map { if (offBeat(it.beat, step.toDouble())) it.copy(beat = it.beat + late.toDouble()) else it }

private fun offBeat(beat: Double, step: Double): Boolean {
    val index = (beat / step).roundToLong()
    return abs(beat / step - index) < 1e-6 && index % 2 == 1L
}

/**
 * Only the steps in the bars [range] of the loop, counted from 1 as they are said, each bar
 * [beats] long: `bars(1..7)` leaves the eighth bar out.
 */
fun StepSequence.bars(range: IntRange, beats: Number = 4): StepSequence {
    // the steps come in order, so the pattern ends with the range rather than being searched for ever
    fun bar(step: Step) = floor(step.beat / beats.toDouble() + 1e-9).toInt() + 1
    return this.dropWhile { bar(it) < range.first }.takeWhile { bar(it) <= range.last }
}
