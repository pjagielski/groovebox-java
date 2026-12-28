package io.groovebox.studio.score

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.pattern.Note
import io.groovebox.live.source.Place
import kotlin.math.floor

/** How brightly a place in the script is lit, the brightest last, by its CSS class [style]. */
enum class Glow(val style: String) {
    /** A whole line, of a note that has no word of its own. */
    LINE("glow-line"),

    /** A note that still sounds. */
    HELD("glow-held"),

    /** A note as it starts. */
    HIT("glow-hit"),
}

/**
 * What of a script is lit at a moment of its jam: the words that the notes sounding then are
 * written at, bright as a pad when hit and dimmer while the note is held, so the rhythm of the
 * code is seen and not only which part of it plays.
 */
object Glows {
    /** How long a hit is bright, in beats, and how much of a note at most, so a run of them flickers. */
    private const val HIT_BEATS = 0.25
    private const val HIT_PART = 0.6

    // a drum is over at once; lit for less than this it would not be seen
    private const val SHORTEST_BEATS = 0.12

    /**
     * The places lit at [beat] of the engine's loop, which may be several of [jam]'s, but for the
     * tracks named in [silent]; none before the first beat, as while nothing plays.
     */
    fun at(jam: LiveJam, beat: Double, silent: Set<String> = emptySet()): Map<Place, Glow> {
        val lit = HashMap<Place, Glow>()
        sounding(jam, beat, silent) { _, note, glow ->
            for (place in note.written.places) lit.merge(place, if (place.line) Glow.LINE else glow, ::maxOf)
        }
        return lit
    }

    /** The tracks of [jam] that sound at [beat], by name, each as bright as its brightest note: its pad. */
    fun tracks(jam: LiveJam, beat: Double, silent: Set<String> = emptySet()): Map<String, Glow> {
        val lit = HashMap<String, Glow>()
        sounding(jam, beat, silent) { track, _, glow -> lit.merge(track.name, glow, ::maxOf) }
        return lit
    }

    private inline fun sounding(jam: LiveJam, beat: Double, silent: Set<String>, light: (LiveTrack, Note, Glow) -> Unit) {
        if (beat < 0) return
        val now = beat - floor(beat / jam.lengthBeats) * jam.lengthBeats
        for (track in jam.tracks) {
            if (track.muted || track.name in silent) continue
            for (note in track.notes) {
                if (note.amp <= 0f || note.beat >= jam.lengthBeats) continue
                val length = maxOf(note.duration, SHORTEST_BEATS)
                val age = age(now - note.beat, jam.lengthBeats, beat)
                if (age < 0 || age >= length || rests(note, beat - age, jam)) continue
                light(track, note, if (age < minOf(HIT_BEATS, length * HIT_PART)) Glow.HIT else Glow.HELD)
            }
        }
    }

    // a pitch that changes from bar to bar may be none in the bar that began the note at [beat]
    private fun rests(note: Note, beat: Double, jam: LiveJam): Boolean {
        val pitch = note.midinote ?: return false
        return pitch.compute(floor(beat / jam.beatsPerBar + BarChords.EPSILON).toInt()) == null
    }

    // how long ago a note began: one still to come in this loop may ring on from the last one
    private fun age(since: Double, loop: Double, beat: Double) = if (since < 0 && beat >= loop) since + loop else since
}
