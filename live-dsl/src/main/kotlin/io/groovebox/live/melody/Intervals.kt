package io.groovebox.live.melody

/**
 * A scale's steps in semitones, one octave of them: `major`, `minor`, `pentatonic`. A scale walks
 * them round and round, up for positive degrees and backwards for negative ones.
 */
@Suppress("ClassName")
sealed class Intervals(val intervals: List<Int>) {

    fun reversed(): Intervals = Simple(this.intervals.reversed())
    fun cycle() = io.groovebox.live.pattern.cycle(*this.intervals.toTypedArray())

    private class Simple(intervals: List<Int>) : Intervals(intervals)

    /** The major scale. */
    object major : Intervals(listOf(2, 2, 1, 2, 2, 2, 1))

    /** The natural minor scale. */
    object minor : Intervals(listOf(2, 1, 2, 2, 1, 2, 2))

    /** The minor pentatonic scale. */
    object pentatonic : Intervals(listOf(3, 2, 2, 3, 2))
}
