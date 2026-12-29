package io.groovebox.live.melody

import io.groovebox.live.pattern.Mini
import io.groovebox.live.pattern.Rests
import io.groovebox.live.pattern.Step
import io.groovebox.live.pattern.StepSequence
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.Word
import io.groovebox.live.source.Written
import kotlin.math.floor

/**
 * A melody written as numbers in a pattern, which are notes once it is told [over] what: the
 * chords of a progression, counted up each chord's own notes, or a scale's degrees.
 */
class Line internal constructor(private val mini: Mini, private val beats: Double) {
    init {
        val wrong = mini.values().firstOrNull { it.toIntOrNull() == null }
        require(wrong == null) { "A line is written in whole numbers, 0 for the root: \"$wrong\" is not one" }
    }

    /**
     * The line in the notes of [chords], each chord lasting [beats], over and over: 0 is the
     * chord's root, the first of it at or above [from], and 1 the next note of the chord up. A bar with no
     * chord is silent.
     */
    fun over(chords: List<ChordSymbol?>, from: Int = C, beats: Number = 4): StepSequence {
        require(chords.isNotEmpty()) { "A line needs a chord at least to be over" }
        val each = beats.toDouble()
        require(each.isFinite() && each > 0) { "A chord needs a positive length: $beats" }
        fun chord(word: Word) = chords[floor(word.beat / each + EPSILON).toInt() % chords.size]
        val words = mini.words(this.beats)
        if (chords.all { it == null }) return emptySequence()
        // Even without a loop length, we can give up once line and chords have both
        // come round to the start together without a single note sounding.
        val round = commonPeriod(mini.size * this.beats, chords.size * each)
        return sequence {
            val rests = Rests()
            var silent = true
            for (word in words) {
                if (silent && word.beat >= round) break
                val chord = chord(word)
                if (chord == null) {
                    if (rests.endLoop(word.beat)) break
                } else {
                    silent = false
                    yield(step(word, chord.tone(word.value.toInt(), from), chord.written))
                }
            }
        }
    }

    /** The line in the degrees of [scale]: 0 is the note it is from. */
    fun over(scale: Scale): StepSequence =
        mini.words(beats).map { step(it, scale.note(it.value.toInt()), Written.NOWHERE) }

    private fun step(word: Word, pitch: Int, of: Written) = Step(word.beat, word.dur, TimeVarMidiNote(pitch), word.written + of)

    private companion object {
        const val EPSILON = 1e-9

        fun commonPeriod(line: Double, chords: Double): Double {
            var a = line
            var b = chords
            while (b > EPSILON * minOf(line, chords)) {
                val remainder = a % b
                a = b
                b = remainder
            }
            return line * kotlin.math.round(chords / a)
        }
    }
}

/**
 * A melody from a pattern of numbers, each row a bar of [beats] and `~` a rest. A note comes
 * after the ones before it, each as many steps as its `@` says or one: `0@6 3@10` is a bar of
 * sixteen with notes on the first and the seventh. What the numbers are is said by [Line.over]:
 *
 * ```
 * + line("0 ~ 3 ~").over(progression("Am9 Fmaj9")).synth("pluck")
 * ```
 */
fun line(pattern: String, beats: Number = 4): Line = Line(Mini.parse(pattern), beats.toDouble())
