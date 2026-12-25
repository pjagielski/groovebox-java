package io.groovebox.live

import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.emptyFXMap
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
)
