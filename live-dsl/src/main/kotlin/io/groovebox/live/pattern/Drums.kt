package io.groovebox.live.pattern

/**
 * The groovebox's drum voices, which punkt did not have: it played sample files only. A
 * [Sample] whose name is a voice's [id] plays that voice, synthesized like the box's own drums,
 * and any other name stays a sample's. The constants are named as the engine's `Drum` enum, so
 * the bridge finds the engine's voice by [name].
 */
enum class DrumVoice(val id: String) {
    KICK("kick"),
    SNARE("snare"),
    CLOSED_HAT("closedHat"),
    OPEN_HAT("openHat"),
    CLAP("clap"),
    FAT_KICK("fatKick");

    override fun toString() = id

    companion object {
        private val byId = entries.associateBy(DrumVoice::id)

        /** The voice called [id], or null for a sample's name. */
        fun of(id: String): DrumVoice? = byId[id]
    }
}

val kick = DrumVoice.KICK
val snare = DrumVoice.SNARE
val closedHat = DrumVoice.CLOSED_HAT
val openHat = DrumVoice.OPEN_HAT
val clap = DrumVoice.CLAP
val fatKick = DrumVoice.FAT_KICK

/** The drum voice this sample plays, or null when it plays a sample file. */
val Sample.drum: DrumVoice? get() = DrumVoice.of(name)

/** The [drum] on each step of these durations, as `repeat(1).sample(kick)`. */
fun Sequence<Number?>.sample(drum: DrumVoice, at: Double = 0.0, amp: Number = 1.0f, track: Int? = null) =
    this.sample(drum.id, at, amp, track)

/** The [drum] on each step. */
fun StepSequence.sample(drum: DrumVoice, amp: Number = 1.0f, track: Int? = null) =
    this.sample(drum.id, amp, track)
