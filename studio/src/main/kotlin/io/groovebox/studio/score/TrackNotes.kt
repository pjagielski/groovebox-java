package io.groovebox.studio.score

import io.groovebox.live.JamBuilder
import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.engine.MasterSpan
import io.groovebox.live.pattern.DrumVoice
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import kotlin.math.floor

/**
 * What a track of the jam plays over its loop, as its band in the score draws it: a row of hits
 * for each drum, a row of blocks for each loop, and its melody by pitch. It is worked out from the jam the script made, once for
 * each evaluation.
 */
data class TrackNotes(
    val name: String,
    /** Whether the script muted the track. */
    val muted: Boolean,
    /** How long the jam's loop is, in beats, and a bar of it. */
    val loop: Double,
    val beatsPerBar: Int,
    val drums: List<DrumRow>,
    val melody: List<MelodyNote>,
) {
    /**
     * The pitches the melody is drawn between, the lowest and the highest it ever plays, and at
     * least an octave, so a line of two notes is not drawn as two slabs.
     */
    val range: IntRange = run {
        val pitches = melody.flatMap { it.pitches }.filterNotNull()
        var low = pitches.minOrNull() ?: 48
        var high = pitches.maxOrNull() ?: 60
        while (high - low < 12) {
            high++
            if (high - low < 12) low--
        }
        low..high
    }

    /** The bar that [beat] of the loop is in, on pass [pass] of it, counted from the start of playing. */
    fun bar(beat: Double, pass: Int): Int = floor((pass * loop + beat) / beatsPerBar + BarChords.EPSILON).toInt()

    /**
     * What sounds at [beat] of playing, in words: the drums hit, the notes by name, or `Am9` for
     * several notes at once in a bar over that one of [chords]. Nothing while nothing plays.
     */
    fun sounding(beat: Double, chords: List<String>): String {
        if (beat < 0) return ""
        val pass = floor(beat / loop).toInt()
        val now = beat - pass * loop
        val hit = drums.filter { row -> row.hits.any { it.lights && it.sounds(now, loop, beat) } }.map { it.name }
        val pitches = melody.filter { it.sounds(now, loop, beat) }.mapNotNull { it.pitch(bar(it.beat, pass)) }.distinct().sorted()
        val chord = chords.getOrNull(floor(now / beatsPerBar).toInt()).orEmpty()
        val notes = if (pitches.size > 2 && chord.isNotEmpty()) listOf(chord) else pitches.map(::nameOf)
        return (hit + notes).joinToString(" ")
    }

    companion object {
        /** The notes of each track of [jam], in its order. */
        fun of(jam: LiveJam): List<TrackNotes> = jam.tracks.map { track ->
            val drums = rows(track.notes.filter { it is Sample || it is Loop })
            val melody = track.notes.filterIsInstance<Synth>().map { MelodyNote(it.beat, it.duration, it.midinote.values, it.amp) }
            TrackNotes(track.name, track.muted, jam.lengthBeats, jam.beatsPerBar, drums, melody)
        }

        /**
         * The effects over the whole mix of [jam] as notes, a row to each for as long as it is on, so its
         * band shows where in the loop a repeat comes; null if the script has none.
         */
        fun master(jam: LiveJam): TrackNotes? = if (jam.master.isEmpty()) null else TrackNotes(
            JamBuilder.MASTER, false, jam.lengthBeats, jam.beatsPerBar,
            // what is on all along is drawn soft and unlit, or it would outshine what comes and goes
            MasterSpan.of(jam).map { span ->
                val comes = span.length < jam.lengthBeats
                DrumRow(span.name, listOf(DrumRow.Hit(span.at, if (comes) 1f else 0.3f, span.length, lights = comes)))
            },
            emptyList())

        // the box's drums in the order of its kit, then any other sample by name
        private fun rows(struck: List<Note>): List<DrumRow> =
            struck.groupBy { if (it is Loop) it.name else (it as Sample).name }
                .map { (name, hits) ->
                    DrumRow(name, hits.map { if (it is Loop) DrumRow.Hit(it.beat, it.amp, it.duration) else DrumRow.Hit(it.beat, it.amp) })
                }
                .sortedWith(compareBy({ DrumVoice.of(it.name)?.ordinal ?: Int.MAX_VALUE }, { it.name }))

        private val NAMES = listOf("c", "c#", "d", "d#", "e", "f", "f#", "g", "g#", "a", "a#", "b")

        /** A pitch by name and octave, as the box names it: 60 is c4. */
        fun nameOf(pitch: Int) = NAMES[Math.floorMod(pitch, 12)] + (Math.floorDiv(pitch, 12) - 1)
    }
}

/** Something drawn in a band, from [beat] of the loop on for [length] beats, [amp] loud. */
sealed interface Drawn {
    val beat: Double
    val length: Double
    val amp: Float

    /** Whether it lights up as it sounds; what is on all along has nothing to tell by it. */
    val lights: Boolean get() = true

    /**
     * Whether it sounds [now] in a loop of [loop] beats. One that rings over the loop's end sounds at
     * the start of the next, and so not before [played] beats have gone by, which is a loop at least.
     */
    fun sounds(now: Double, loop: Double, played: Double): Boolean {
        val age = if (now < beat && played >= loop) now + loop - beat else now - beat
        return age >= 0 && age < length
    }
}

/** One drum or loop of a track, by the name the script gave it, and where it is hit how hard. */
data class DrumRow(val name: String, val hits: List<Hit>) {
    /** A hit at [beat] of the jam's loop, [amp] loud; a sixteenth long, as the box's steps are, unless it is a loop's. */
    data class Hit(override val beat: Double, override val amp: Float, override val length: Double = 0.25,
                   override val lights: Boolean = true) : Drawn
}

/** A note of a melody: when, for how long, how loud, and its pitch in each bar, taken in turn, null where it rests. */
data class MelodyNote(override val beat: Double, override val length: Double, val pitches: List<Int?>, override val amp: Float) : Drawn {
    /** The pitch the note plays in [bar], counted from the start of playing, or null if it rests in it. */
    fun pitch(bar: Int): Int? = pitches[Math.floorMod(bar, pitches.size)]
}
