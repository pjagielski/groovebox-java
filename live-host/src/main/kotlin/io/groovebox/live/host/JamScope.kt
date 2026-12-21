package io.groovebox.live.host

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.emptyFXMap
import io.groovebox.live.param.toValues
import io.groovebox.live.pattern.Note

/**
 * Keeps a script's builders to the scope they belong to: inside a `track { }` block, `track` and
 * `bpm` of the jam around it are not reachable by accident.
 */
@DslMarker
annotation class LiveDsl

/**
 * What a `*.live.kts` script is run on: it sets the tempo and the loop and declares its tracks,
 * and the host makes a [LiveJam] of it once the script is done. Numbers are [Number] so that
 * `bpm = 128` reads as it is written, without a `.0`.
 *
 * ```
 * bpm = 124
 * beats = 8
 * track("bass") {
 *     gain = 0.8
 *     +Synth(0.0, 1.0, "lead", TimeVarMidiNote(36))
 * }
 * ```
 */
@LiveDsl
class JamScope {
    /** The tempo, in beats a minute. */
    var bpm: Number = 120.0

    /** How long the loop is, in beats; it plays round from its start. */
    var beats: Number = 4.0

    /** How many beats make a bar, for the studio's clock. */
    var beatsPerBar: Int = 4

    private val tracks = linkedMapOf<String, LiveTrack>()

    /**
     * Declares the track [name] with what [block] puts in it. Tracks are known by name from one
     * jam to the next, so a name may be declared only once in a script.
     */
    fun track(name: String, block: TrackScope.() -> Unit) {
        require(name !in tracks) { "track \"$name\" is declared twice" }
        tracks[name] = TrackScope(name).apply(block).build()
    }

    /** Declares the track [name] playing [notes], with nothing else set. */
    fun track(name: String, notes: Iterable<Note>) = track(name) { +notes }

    /** The jam the script declared; [LiveJam] checks that the numbers make sense. */
    fun build(): LiveJam = LiveJam(bpm.toDouble(), beats.toDouble(), tracks.values.toList(), beatsPerBar)
}

/** One track of a [JamScope]: its notes, its gain, whether it is muted and its effects. */
@LiveDsl
class TrackScope internal constructor(private val name: String) {
    /** The notes of the track in the loop, in any order. */
    val notes = mutableListOf<Note>()

    /** How loud the track is, 1 being as it comes. */
    var gain: Number = 1.0

    /** A muted track keeps its place, and its synth, but is not heard. */
    var muted: Boolean = false

    private var fxs: FXMap = emptyFXMap()

    /** Adds the note to the track. */
    operator fun Note.unaryPlus() {
        notes += this
    }

    /** Adds every note to the track. */
    operator fun Iterable<Note>.unaryPlus() {
        notes += this
    }

    /** Puts the effect [fx] on the whole track, or changes the params of the one already there. */
    fun fx(fx: String, vararg params: Pair<String, Number>) {
        fxs = fxs.withFX(fx, *params.toValues())
    }

    internal fun build() = LiveTrack(name, notes.toList(), gain.toFloat(), muted, fxs)
}
