package io.groovebox.live.engine

import io.groovebox.model.Drum
import io.groovebox.session.Sounds
import java.util.Locale

/**
 * The synths a script can name: the box's own patches by their names, and punkt's SynthDefs by
 * theirs, each played by the box patch nearest it, so a script written for punkt plays as it is.
 */
object SynthNames {
    /** punkt's SynthDefs and the box patch that plays each. */
    val punkt: Map<String, String> = mapOf(
        "tb303" to "acid",
        "lead" to "anthem",
        "tr808" to "sub",
        "bass8" to "sub",
        "plucklead" to "pluck",
        "dafunk" to "funk",
        "da-funk" to "funk",
        "rhodes" to "chords",
    )

    /** The one synth that is no patch of the box's: punkt's `piano`, played by a [io.groovebox.synth.PianoSynth]. */
    const val PIANO = "piano"

    /** Every name a script may use, in order. */
    fun known(): List<String> = (Sounds.synthNames() + punkt.keys + PIANO).sorted()

    /** The box patch [name] is played by; an unknown name fails with the names there are. */
    fun boxName(name: String): String {
        val lower = name.lowercase(Locale.ROOT)
        if (lower in Sounds.synthNames()) return lower
        return punkt[lower] ?: throw IllegalArgumentException("Unknown synth \"$name\", expected one of ${known()}")
    }
}

/**
 * The drum a sample name is played on, unless a file of the script's own folders has the name (see
 * [Recordings]). The engine ships no samples, only its six drum voices, so a name is a drum by the box's name for it (`kick`, `closedHat`, `CLOSED_HAT`, `closed-hat`) or by
 * the stem of a sample's file name as punkt's kits had them: `bd_haus` is a kick, `hat_2` a closed
 * hat, `claps` a clap.
 */
object DrumNames {
    // by the name with case, dashes and underscores gone, so every way of writing it is one
    private val box = Drum.entries.associateBy { normal(it.name) } + mapOf("hat" to Drum.CLOSED_HAT)

    private val VOICES = listOf("kick", "fatKick", "snare", "clap", "closedHat", "openHat")

    // the part of a sample's file name before its first underscore
    private val stems = mapOf(
        "bd" to Drum.KICK, "kick" to Drum.KICK,
        "fbd" to Drum.FAT_KICK,
        "sn" to Drum.SNARE, "sd" to Drum.SNARE, "snare" to Drum.SNARE,
        "cp" to Drum.CLAP, "clap" to Drum.CLAP, "claps" to Drum.CLAP,
        "hh" to Drum.CLOSED_HAT, "hat" to Drum.CLOSED_HAT, "ch" to Drum.CLOSED_HAT,
        "oh" to Drum.OPEN_HAT,
    )

    /** The names that are whole ones: the box's, then punkt's stems, each a drum with nothing after it. */
    fun names(): List<String> = (VOICES + stems.keys.sorted()).distinct()

    /** What an error lists: the box's names, then punkt's stems. */
    fun known(): List<String> =
        VOICES + stems.keys.sorted().map { "${it}_*" }

    /** The drum [name] plays; an unknown name fails with the names there are. */
    fun drum(name: String): Drum =
        find(name) ?: throw IllegalArgumentException("Unknown sample \"$name\", expected one of ${known()}")

    /** Whether [name] is one of the kit's. */
    fun isDrum(name: String): Boolean = find(name) != null

    /** Whether [name] is a kick, which the sidechain ducks to. */
    fun isKick(name: String): Boolean = find(name) in setOf(Drum.KICK, Drum.FAT_KICK)

    private fun find(name: String): Drum? =
        box[normal(name)] ?: stems[name.substringBefore('_').lowercase(Locale.ROOT)]

    private fun normal(name: String) = name.lowercase(Locale.ROOT).filter { it != '_' && it != '-' && it != ' ' }
}
