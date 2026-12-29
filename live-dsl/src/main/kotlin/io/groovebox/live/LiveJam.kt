package io.groovebox.live

import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.WithFX
import io.groovebox.live.fx.emptyFXMap
import io.groovebox.live.param.KnobNumber
import io.groovebox.live.param.Value
import io.groovebox.live.param.WithParams
import io.groovebox.live.pattern.Note

/**
 * What a script makes: a loop of [lengthBeats] at [bpm], with its tracks. The script host builds
 * one each time a script runs, and the engine plays the newest from its next loop on.
 */
data class LiveJam(
    val bpm: Double,
    val lengthBeats: Double,
    val tracks: List<LiveTrack>,
    val beatsPerBar: Int = 4,
    /** The folders of recordings the script plays from, as it wrote them, the first looked in first. */
    val sounds: List<String> = emptyList(),
    /** The effects over the whole mix, by the names a script's `master { }` gives them. */
    val master: FXMap = emptyFXMap(),
) {
    init {
        require(bpm > 0) { "bpm must be positive: $bpm" }
        require(lengthBeats > 0) { "a loop must be longer than nothing: $lengthBeats beats" }
        require(beatsPerBar > 0) { "a bar must have beats: $beatsPerBar" }
    }

    /**
     * Works out every computed param of the jam at [beat] and forgets what it came to. The numbers
     * are the script's own code, which can throw or never end, and the place to find that out is where
     * the script runs, on a thread that can be let go of.
     */
    fun compute(beat: Double) {
        fun FXMap.compute() = values.forEach { it.params.compute(beat) }
        for (track in tracks) {
            track.fxs.compute()
            for (note in track.notes) {
                (note as? WithParams<*>)?.params?.compute(beat)
                (note as? WithFX<*>)?.fxs?.compute()
            }
        }
        master.compute()
    }

    /** The knobs the script made with `knob(…)` that a param or a gain came from, one for each place it did. */
    fun knobs(): List<KnobNumber> {
        fun Map<String, Value>.knobs() = values.flatMap {
            ((it as? Value.Fixed)?.value as? KnobNumber)?.knobs().orEmpty()
        }
        fun FXMap.knobs() = values.flatMap { it.params.knobs() }
        return tracks.flatMap { track ->
            track.gainKnob?.knobs().orEmpty() + track.fxs.knobs() + track.notes.flatMap { note ->
                (note as? WithParams<*>)?.params?.knobs().orEmpty() + (note as? WithFX<*>)?.fxs?.knobs().orEmpty()
            }
        } + master.knobs()
    }

    companion object {
        /** A jam with nothing in it, the one that plays before any script has run. */
        fun silent(bpm: Double = 120.0) = LiveJam(bpm, 4.0, emptyList())
    }
}

/**
 * A track of a [LiveJam]: its notes in the loop and how it is mixed. A track is known by its name
 * from one jam to the next, so its synth, its knobs and its effect tails carry on.
 */
data class LiveTrack(
    val name: String,
    val notes: List<Note>,
    val gain: Float = 1.0f,
    val muted: Boolean = false,
    val fxs: FXMap = emptyFXMap(),
    /** The knob the [gain] came from, if the script gave it one. */
    val gainKnob: KnobNumber? = null,
)
