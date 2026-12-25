package io.groovebox.live.melody

import io.groovebox.live.pattern.TimeVar
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.mapPlaced

/** Degrees of a scale sounded together: one for a note, several for a chord. */
data class Degrees(val degrees: List<Int>) {
    constructor(vararg degrees: Int) : this(degrees.toList())
}

/**
 * Degrees that change from bar to bar: the first in the first bar, the second in the next. A null
 * is a rest.
 */
data class TimeVarDegrees(override val values: List<Degrees?>) : TimeVar<Degrees?> {

    /**
     * The pitches in [scale], one bar-changing pitch for each voice of the chord. The n-th
     * degree of each bar's chord make the n-th pitch, so as many pitches come out as the
     * smallest chord has degrees.
     */
    fun toMidiNotes(scale: Scale): List<TimeVarMidiNote> {
        val minSize = values.filterNotNull().minOfOrNull { it.degrees.size } ?: return emptyList()
        val result = ArrayList<TimeVarMidiNote>(minSize)
        val iterators = values.filterNotNull().map { it.degrees.iterator() }
        var i = 0
        while (i < minSize) {
            val degs = iterators.map { it.next() }.map(scale::note)
            if (degs.isNotEmpty()) {
                result.add(TimeVarMidiNote(degs))
            }
            i++
        }
        return result
    }
}

fun degrees(degs: List<Int?>) = degs.map { it.toDegrees() }.asSequence()
fun degrees(degs: Sequence<Int?>) = degs.mapPlaced { it.toDegrees() }

@JvmName("iterableListChords") fun chords(chords: Iterable<List<Int>>) = chords.map { Degrees(it) }.asSequence()
@JvmName("varargChords") fun chords(vararg chords: Chord?) = chords.map { it?.degrees()?.let(::Degrees) }.asSequence()
@JvmName("iterableChords") fun chords(chords: Iterable<Chord?>) = chords.map { it?.degrees()?.let(::Degrees) }.asSequence()
@JvmName("sequenceChords") fun chords(chords: Sequence<Chord?>) = chords.map { it?.degrees()?.let(::Degrees) }

fun Int?.toDegrees() = this?.let { Degrees(it) }
fun Iterable<Chord?>.toDegrees(): Sequence<Degrees?> = this.map { it?.degrees()?.let(::Degrees) }.asSequence()
fun Sequence<Chord?>.toDegrees(): Sequence<Degrees?> = this.map { it?.degrees()?.let(::Degrees) }
fun List<Chord?>.toDegreesList(): List<Degrees?> = this.map { it?.degrees()?.let(::Degrees) }

/** Degrees that change from bar to bar, the n-th bar taking the next value of the n-th sequence. */
@JvmName("timevarsDegrees")
fun timevars(vararg degrees: Sequence<Int?>): Sequence<TimeVarDegrees?> {
    val iterators = degrees.map { seq -> seq.iterator() }
    return generateSequence {
        val nextDegrees = iterators.map { it.next() }.map { it.toDegrees() }
        TimeVarDegrees(nextDegrees)
    }
}

/** Chords that change from bar to bar, the n-th bar taking the next value of the n-th sequence. */
@JvmName("timevarsChords")
fun timevars(vararg chords: Sequence<Chord?>): Sequence<TimeVarDegrees?> {
    val iterators = chords.map { seq -> seq.iterator() }
    return generateSequence {
        val nextChords = iterators.map { it.next() }
        TimeVarDegrees(nextChords.toDegreesList())
    }
}
