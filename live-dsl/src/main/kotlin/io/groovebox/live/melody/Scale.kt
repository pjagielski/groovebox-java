package io.groovebox.live.melody

import io.groovebox.live.pattern.Step
import io.groovebox.live.pattern.StepSequence
import io.groovebox.live.pattern.mapPlaced
import io.groovebox.live.pattern.placed
import io.groovebox.live.source.Written
import kotlin.math.absoluteValue

/**
 * A scale from the pitch [from], by its [intervals]. Melodies are written in its degrees: 0 is
 * [from], 1 the next note up, -1 the next one down, and a phrase pairs degrees with durations.
 */
class Scale(val from: Int, val intervals: Intervals) {

    fun low() = Scale(from.low(), intervals)
    fun high() = Scale(from.high(), intervals)

    /** The pitch of [degree]. */
    fun note(degree: Int): Int {
        return when {
            degree > 0 -> findNote(degree, intervals.cycle(), Int::plus)
            degree < 0 -> findNote(degree, intervals.reversed().cycle(), Int::minus)
            else -> from
        }
    }

    /** The pitches of [chord]. */
    fun chord(chord: Chord): List<Int> = chord.degrees().map(this::note)

    /**
     * Steps playing [degrees] for [durations], taken in pairs: a null degree is a rest that
     * lasts its duration, and the phrase ends when either runs out.
     */
    fun phrase(degrees: Sequence<Degrees?>, durations: Sequence<Number?>, at: Double = 0.0) =
        phrase(degrees.mapPlaced { TimeVarDegrees(listOf(it)) }, durations.placed().iterator(), at)

    fun phrase(degrees: Sequence<Degrees?>, durations: List<Number?>, at: Double = 0.0) =
        phrase(degrees.mapPlaced { TimeVarDegrees(listOf(it)) }, durations.asSequence().placed().iterator(), at)

    @JvmName("timeVarPhrase")
    fun phrase(degrees: Sequence<TimeVarDegrees?>, durations: List<Number?>, at: Double = 0.0) =
        phrase(degrees, durations.asSequence().placed().iterator(), at)

    @JvmName("timeVarPhrase")
    fun phrase(degrees: Sequence<TimeVarDegrees?>, durations: Sequence<Number?>, at: Double = 0.0) =
        phrase(degrees, durations.placed().iterator(), at)

    private fun phrase(vars: Sequence<TimeVarDegrees?>, durIt: Iterator<Pair<Number?, Written>>, at: Double = 0.0): StepSequence {
        var current = at
        return vars.placed().map { (timeVar, degree) ->
            if (!durIt.hasNext()) return@map null
            val (length, duration) = durIt.next()
            length?.let { dur ->
                val ret = timeVar?.toMidiNotes(this)?.map { note -> Step(current, dur.toDouble(), note, degree + duration) }?.asSequence()
                current += dur.toDouble()
                ret
            } ?: sequenceOf()
        }.takeWhile { it != null }.filterNotNull().flatten()
    }

    private fun findNote(degree: Int, intervals: Sequence<Int>, next: (Int, Int) -> Int): Int {
        var prev = from
        return intervals
            .map { prev = next(prev, it); prev }
            .take(degree.absoluteValue)
            .last()
    }
}
