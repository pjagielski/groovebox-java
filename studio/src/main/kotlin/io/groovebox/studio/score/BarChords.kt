package io.groovebox.studio.score

import io.groovebox.live.LiveJam
import kotlin.math.ceil
import kotlin.math.floor

/** The bars of a jam's loop, for the ruler over a track: how many there are, and over which chords. */
object BarChords {
    /** What a beat may be out by and still be on the bar line it was meant for. */
    internal const val EPSILON = 1e-6

    /** How many bars the loop of [jam] has, the last one perhaps short. */
    fun bars(jam: LiveJam): Int = ceil(jam.lengthBeats / jam.beatsPerBar - EPSILON).toInt().coerceAtLeast(1)

    /**
     * What is played over in each bar of [jam], as it is printed, `E7♭9`: the chords its notes say
     * they are of, in the order they come, or nothing where the script names none.
     */
    fun of(jam: LiveJam): List<String> {
        val named = List(bars(jam)) { sortedMapOf<Double, String>() }
        for (note in jam.tracks.flatMap { it.notes }) {
            val chord = note.written.chord ?: continue
            val bar = floor(note.beat / jam.beatsPerBar + EPSILON).toInt()
            named.getOrNull(bar)?.putIfAbsent(note.beat, chord)
        }
        return named.map { bar -> bar.values.distinct().joinToString(" ") { printed(it) } }
    }

    // the b of a name is always a flat: the letters of a root are capitals, and no quality has another
    private fun printed(chord: String) = chord.replace('b', '♭').replace('#', '♯')
}
