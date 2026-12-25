package io.groovebox.live

import io.groovebox.live.fx.FX
import io.groovebox.live.fx.FXMap
import io.groovebox.live.param.Computable
import io.groovebox.live.param.Const
import io.groovebox.live.param.KnobNumber
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.param.toValues
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.PatternBuilder
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth

/**
 * A [LiveJam] of [beats] at [bpm], from the patterns and tracks in [body]:
 *
 * ```
 * jam(bpm = 100, beats = 8) {
 *     + repeat(1).sample(kick)
 *     track("bass") {
 *         delay(level = 0.5, echo = 0.75)
 *         + scale.low().phrase(degrees(cycle(0, -4)), cycle(2.0)).synth("tr808")
 *     }
 * }
 * ```
 */
fun jam(bpm: Number = 120, beats: Number = 8, beatsPerBar: Int = 4, body: JamBuilder.() -> Unit): LiveJam {
    val builder = JamBuilder(bpm, beats, beatsPerBar)
    body.invoke(builder)
    return builder.toJam()
}

/**
 * What a jam is written in. Patterns added at the top find a track of their own: a note put on a
 * track with `.track(n)` goes to track `n`, a synth's note to the track named after the synth, a
 * sample (a drum voice or a sample file) to `drums` and a loop to the track named after it. That
 * way punkt's scripts, which had numbered tracks and no names, play as they are, and each synth
 * keeps a track, and so a voice, of its own from one jam to the next.
 *
 * It is also what a `*.live.kts` script runs on, so a script is the body of a `jam { }`: it sets
 * `bpm = 124` and `beats = 8` as it pleases, before or after its patterns. Numbers are [Number]
 * so that they read as they are written, without a `.0`.
 */
class JamBuilder(var bpm: Number = 120, beats: Number = 8, var beatsPerBar: Int = 4) : PatternBuilder(beats) {

    private val tracks = LinkedHashMap<String, TrackBuilder>()
    private val sounds = mutableListOf<String>()
    private val master = MasterBuilder()

    /**
     * Takes samples and loops from [folder] too, from its `samples` and `loops`: `sounds("../punkt-work")`.
     * It is found from where the studio was started. A file there comes before a drum of the same name,
     * and of two folders with the same file the first one named has it.
     */
    fun sounds(folder: String) {
        sounds += folder
    }

    /** The track called [name], with the patterns and settings in [body]. */
    fun track(name: String, body: TrackBuilder.() -> Unit = {}): TrackBuilder =
        tracks.getOrPut(name) { TrackBuilder(name, beats) }.apply(body)

    /** The track called [name], playing [notes] and nothing else set. */
    fun track(name: String, notes: Iterable<Note>): TrackBuilder = track(name) { +notes }

    /** Track [index], where the notes put on it with `.track(index)` go: punkt's `tracks[1]`. */
    fun track(index: Int, body: TrackBuilder.() -> Unit = {}): TrackBuilder = track(index.toString(), body)

    /** The effects over the whole mix, set in [body]; a second block adds to the first. */
    fun master(body: MasterBuilder.() -> Unit) {
        master.body()
    }

    /** The jam: the tracks declared, in order, then the ones the top's patterns made. */
    fun toJam(): LiveJam {
        // a track is as long as the jam, whatever the jam's length was when it was declared
        tracks.values.forEach { it.beats = beats }
        val loose = build().groupBy(::trackOf)
        val names = (tracks.keys + loose.keys).distinct()
        val overMix = master.toFXMap()
        require(overMix.isEmpty() || MASTER !in names) { "A track cannot be called $MASTER beside a $MASTER { }: they would be one name for two things" }
        val liveTracks = names.map { name ->
            val declared = tracks[name]
            val notes = ((declared?.build() ?: emptyList()) + (loose[name] ?: emptyList()))
                .sortedWith(compareBy(Note::beat, { it.midinote?.first() ?: 0 }))
            declared?.toTrack(notes) ?: LiveTrack(name, notes)
        }
        val jam = LiveJam(bpm.toDouble(), beats.toDouble(), liveTracks, beatsPerBar, sounds.toList(), overMix)
        for ((name, knobs) in jam.knobs().groupBy { it.name }) {
            require(knobs.distinctBy { listOf(it.at, it.min, it.max) }.size == 1) {
                "Two knobs are called $name: a knob is known by its name, so keep one in a val and use it twice"
            }
        }
        return jam
    }

    private fun trackOf(note: Note): String = note.track?.toString() ?: when (note) {
        is Synth -> note.name
        is Sample -> DRUMS
        is Loop -> note.name
        else -> note.javaClass.simpleName
    }

    companion object {
        /** The track the top's samples and drum voices go to. */
        const val DRUMS = "drums"

        /** What the effects over the whole mix are called where the tracks are called by their names. */
        const val MASTER = "master"
    }
}

/**
 * A track of a jam: its patterns, its level, and the effects on the whole track, which punkt
 * called global: `reverb`, `delay`, `djf`, `hpf`, `pan`, `comp` and `chorus`, by those names in [LiveTrack.fxs].
 */
class TrackBuilder(val name: String, beats: Number) : PatternBuilder(beats) {

    /** The track's level, 1 as it is. */
    var gain: Number = 1.0

    /** Whether the track is silent, its notes kept, so the engine page can show it. */
    var muted: Boolean = false

    private var fxs = FXMap()

    /** Silences the track. */
    fun mute() {
        muted = true
    }

    @JvmName("fxN") fun fx(name: String, vararg params: Pair<String, Number>) = fx(name, *params.toValues())
    @JvmName("fxC") fun fx(name: String, vararg params: Pair<String, Computable>) = fx(name, *params.toValues())

    /** The effect [name] on the whole track; a second call replaces its params. */
    fun fx(name: String, vararg params: Pair<String, Value>) {
        fxs = FXMap(fxs.fxMap + (name to FX(name, ParamMap(*params))))
    }

    fun reverb(level: Number, drywet: Number, damp: Number) =
        fx("reverb", "level" to level, "drywet" to drywet, "damp" to damp)

    /** Repeats [echo] beats apart, [level] loud, that die away in [echotime] beats. */
    fun delay(level: Number, echo: Number, echotime: Number = 2.0) =
        fx("delay", "level" to level, "echo" to echo, "echotime" to echotime)

    fun djf(cutoff: Number, res: Number = 0.9) = fx("djf", "cutoff" to cutoff, "res" to res)

    fun djf(cutoff: Computable, res: Computable = Const(0.9)) = fx("djf", "cutoff" to cutoff, "res" to res)

    /** Takes out what is under [cutoff], in hertz. */
    fun hpf(cutoff: Number, res: Number = 0.2) = fx("hpf", "cutoff" to cutoff, "res" to res)

    /** Where the track is between the ears: -1 the left, 1 the right. */
    fun pan(pos: Number) = fx("pan", "pos" to pos)

    fun pan(pos: Computable) = fx("pan", "pos" to pos)

    fun comp(level: Number = 1, dist: Number = 1) = fx("comp", "level" to level, "dist" to dist)

    fun chorus(bright: Number = 0.0, pos: Number = 0.0) = fx("chorus", "bright" to bright, "pos" to pos)

    internal fun toTrack(notes: List<Note>) = LiveTrack(name, notes, gain.toFloat(), muted, fxs, gain as? KnobNumber)
}
