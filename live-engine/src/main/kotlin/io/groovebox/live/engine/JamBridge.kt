package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.EffectSource
import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FXMap
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.model.MelodyTrack
import io.groovebox.model.MixGain
import io.groovebox.model.Note
import io.groovebox.model.Song
import io.groovebox.model.Voice
import io.groovebox.session.Instrument
import io.groovebox.synth.EffectParams
import io.groovebox.synth.PitchSynth
import io.groovebox.synth.SynthEffects
import io.groovebox.synth.SynthSetting
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Turns each [LiveJam] a script makes into what the engine plays, and remembers the synths it
 * made for the last one. A synth is known by its track's name and the synth's name, so the same
 * track playing the same synth in the next jam keeps its instrument, and with it the voices that
 * are sounding, its channel and its effects' tails; a synth the new jam no longer has is let go
 * of, to die away.
 *
 * Not safe for two threads at once: the engine compiles one jam at a time.
 */
class JamBridge {
    private var instruments = mapOf<PartKey, Played>()
    private var drumChannels = mapOf<String, DrumChannel>()

    /**
     * What [jam] plays, checked through: an unknown synth, sample, param or effect fails here,
     * with the names there are, and the synths of the last jam are left as they were.
     */
    fun compile(jam: LiveJam): CompiledJam {
        val names = jam.tracks.map { it.name }
        val twice = names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        require(twice.isEmpty()) { "Two tracks are called ${twice.joinToString()}: a track is known by its name" }

        val repeats = repeats(jam)
        val keptInstruments = mutableMapOf<PartKey, Played>()
        val keptChannels = mutableMapOf<String, DrumChannel>()
        val lanes = jam.tracks.map { track -> lane(jam, track, repeats, keptInstruments, keptChannels) }
        val compiled = CompiledJam(jam, jam.lengthBeats * repeats, lanes)
        // every param and effect worked out once, so a name that is wrong fails now, not on a beat
        compiled.parts.forEach { it.check() }
        instruments = keptInstruments
        drumChannels = keptChannels
        return compiled
    }

    private fun lane(
        jam: LiveJam, track: LiveTrack, repeats: Int,
        keptInstruments: MutableMap<PartKey, Played>, keptChannels: MutableMap<String, DrumChannel>,
    ): Lane {
        val parts = mutableListOf<LanePart>()
        val samples = samples(jam, track)
        val loops = track.notes.filterIsInstance<Loop>()
        require(loops.isEmpty()) { "Loops are not played yet: \"${loops.first().name}\" on track \"${track.name}\"" }
        val others = track.notes.filter { it !is Sample && it !is Synth && it !is Loop }
        require(others.isEmpty()) { "The engine cannot play a ${others.first()::class.simpleName} on track \"${track.name}\"" }

        if (samples.isNotEmpty()) {
            val channel = if (merged(track.fxs, samples.map { it.fxs }).isEmpty()) null else drumChannels[track.name] ?: DrumChannel()
            if (channel != null) keptChannels[track.name] = channel
            val notes = unrolled(jam, samples, repeats) { sample, beat, _ ->
                Note(beat, DrumNames.drum(sample.name), positive(sample.duration, DRUM_BEATS), velocity(sample.amp))
            }
            parts += LanePart(notes, SILENT, channel, channel?.let { DrumPart.of(it, jam, track) })
        }

        for ((name, played) in synths(jam, track)) {
            val key = PartKey(track.name, name)
            val synth = instruments[key] ?: Played(Instrument.of(SynthNames.boxName(name)))
            keptInstruments[key] = synth
            val notes = unrolled(jam, played, repeats) { note, beat, bar ->
                val pitch = note.midinote.compute(bar)
                require(pitch in 0..127) { "Note $pitch of synth \"${note.name}\" on track \"${track.name}\" is not a MIDI note, 0 to 127" }
                Note(beat, Voice.Pitch(pitch), positive(note.duration, SHORTEST_BEATS), velocity(note.amp))
            }
            parts += LanePart(notes, synth.instrument.synth(), null, SynthPart.of(synth, name, jam, track))
        }

        // a track with nothing to play still has its lane, which is one silent track of the song
        if (parts.isEmpty()) parts += LanePart(emptyList(), SILENT, null, null)
        return Lane(track.name, level(track), track.muted, parts)
    }

    /**
     * The notes of every pass of an unrolled loop, each made by [make] at its beat in the engine's
     * loop and for its bar counted from the start of playing, which is what a pitch that changes
     * from bar to bar is chosen by.
     */
    private fun <N : io.groovebox.live.pattern.Note> unrolled(
        jam: LiveJam, notes: List<N>, repeats: Int, make: (N, Double, Int) -> Note,
    ): List<Note> = (0 until repeats).flatMap { pass ->
        notes.map { note ->
            val beat = pass * jam.lengthBeats + note.beat
            make(note, beat, floor(beat / jam.beatsPerBar + EPSILON).toInt())
        }
    }.sortedBy { it.beat() }

    private companion object {
        /** How long a drum note is held when the script gives it no length: the whole hit sounds anyway. */
        const val DRUM_BEATS = 0.25
        const val SHORTEST_BEATS = 1.0 / 64
        /** The most passes a loop is unrolled to, so a pitch's cycle of bars plays through. */
        const val MAX_REPEATS = 64
        const val EPSILON = 1e-9

        val SILENT = PitchSynth { _, _, _ -> throw IllegalStateException("a drum track has no synth to render") }

        fun positive(beats: Double, otherwise: Double) = if (beats > 0.0) beats else otherwise

        fun velocity(amp: Float) = amp.coerceIn(0f, 1f)

        /**
         * How many times the loop has to be played over before every pitch that changes from bar to
         * bar comes round to its first again: the engine's loop is that many of the script's. One,
         * for a jam whose pitches stay.
         */
        fun repeats(jam: LiveJam): Int {
            val period = jam.tracks.flatMap { it.notes }.mapNotNull { it.midinote?.values?.size }
                .filter { it > 1 }.fold(1L) { a, b -> lcm(a, b.toLong()) }
            if (period == 1L) return 1
            for (passes in 1..MAX_REPEATS) {
                val bars = passes * jam.lengthBeats / jam.beatsPerBar
                if (abs(bars - bars.roundToLong()) < EPSILON && bars.roundToLong() % period == 0L) return passes
            }
            return MAX_REPEATS
        }

        fun lcm(a: Long, b: Long): Long = a / gcd(a, b) * b
        tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    }
}

/** The samples of [track] that are in the loop of [jam], which are the ones played. */
private fun samples(jam: LiveJam, track: LiveTrack): List<Sample> =
    track.notes.filterIsInstance<Sample>().filter { inLoop(jam, it.beat) }

/** The notes of each of the synths of [track] in the loop of [jam], by the synth's name in lower case. */
private fun synths(jam: LiveJam, track: LiveTrack): Map<String, List<Synth>> =
    track.notes.filterIsInstance<Synth>().filter { inLoop(jam, it.beat) }.groupBy { it.name.lowercase(Locale.ROOT) }

private fun inLoop(jam: LiveJam, beat: Double) = beat >= 0.0 && beat < jam.lengthBeats

private fun level(track: LiveTrack) = track.gain.coerceIn(0f, MixGain.MAX)

/** The track's effects with those of its notes, the first to set a param keeping it. */
private fun merged(track: FXMap, notes: List<FXMap>): FXMap {
    var merged = track.fxMap
    for (fxs in notes) {
        for ((name, fx) in fxs) {
            val before = merged[name]
            merged = merged + (name to (before?.copy(params = ParamMap(fx.params.paramMap + before.params.paramMap)) ?: fx))
        }
    }
    return FXMap(merged)
}

/** A synth on a track: the track's name and the synth's name as the script wrote it. */
internal data class PartKey(val track: String, val synth: String)

/**
 * The instrument a track's synth is played by, and its patch as it came, which every set of a
 * script's params starts from: an instrument outlives the jams that turn it.
 */
internal class Played(val instrument: Instrument) {
    val patch: SynthSetting = instrument.setting()
}

/**
 * One of a [LiveJam]'s tracks as the engine plays it: a song track for its drums and one for each
 * synth it plays, in that order, each the engine's own channel.
 */
class Lane internal constructor(
    /** The track's name, which the engine page labels the lane with. */
    val name: String,
    internal val gain: Float,
    /** Whether the script muted the track. */
    val muted: Boolean,
    internal val parts: List<LanePart>,
) {
    /** How many of the engine's tracks, and so its channels, the lane plays on. */
    val channels: Int get() = parts.size

    /** The lane with its level and its knobs as [track] of [jam] has them, playing what it played. */
    internal fun turned(jam: LiveJam, track: LiveTrack) =
        Lane(name, level(track), muted, parts.map { LanePart(it.notes, it.synth, it.channel, it.sound?.turned(jam, track)) })
}

/** One track of the song: its notes, the synth that plays them, and its knobs, if it has any. */
internal class LanePart(val notes: List<Note>, val synth: PitchSynth, val channel: EffectSource?, val sound: Sound?)

/**
 * The newest jam compiled, as the engine plays it: the song and its synths, and the knobs that are
 * set from the script's params, now and, for a param that is computed, on every step of the beat.
 */
class CompiledJam internal constructor(
    /** The jam this was compiled from. */
    val source: LiveJam,
    /** How long the engine's loop is: the script's, played over until its pitches come round. */
    val lengthBeats: Double,
    /** The tracks, in the script's order. */
    val lanes: List<Lane>,
    // every song this jam was handed to the engine as: each mute makes another, and the engine says
    // which one is heard by identity
    private val songs: MutableSet<Song> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap())),
) {
    internal val parts: List<Sound> = lanes.flatMap { lane -> lane.parts.mapNotNull { it.sound } }

    /** Whether a param moves as the jam plays, so it has to be set again on every step. */
    val moves: Boolean = parts.any { it.moves }

    /** The engine's jam, with every lane [muted] says silent as well as those the script muted. */
    fun jam(muted: (String) -> Boolean = { false }): AudioEngine.Jam {
        val tracks = mutableListOf<MelodyTrack>()
        val synths = mutableListOf<PitchSynth>()
        for (lane in lanes) {
            val gain = if (lane.muted || muted(lane.name)) 0f else lane.gain
            for (part in lane.parts) {
                tracks += MelodyTrack(part.notes, lengthBeats, gain, part.channel)
                synths += part.synth
            }
        }
        // a jam with no tracks is still a loop of its length, with nothing in it
        if (tracks.isEmpty()) {
            tracks += MelodyTrack(emptyList(), lengthBeats, 0f)
            synths += PitchSynth { _, _, _ -> throw IllegalStateException("an empty jam has no synth to render") }
        }
        val song = Song(source.bpm, source.beatsPerBar, tracks.toList())
        songs += song
        return AudioEngine.Jam(song, synths, listOf(AudioEngine.Jam.HERE))
    }

    /**
     * This jam with its knobs as [turned] has them, which is its own source with nothing but knobs
     * turned. It plays the same notes on the same synths, so the engine that is playing this one is
     * playing that one too.
     */
    fun turned(turned: LiveJam) =
        CompiledJam(turned, lengthBeats, lanes.zip(turned.tracks) { lane, track -> lane.turned(turned, track) }, songs)

    /** Whether [song] is one this jam was handed to the engine as. */
    fun plays(song: Song?): Boolean = song != null && song in songs

    /** Sets every knob as the script's params have it at [beat], counted from the start of playing. */
    fun applyAt(beat: Double) = parts.forEach { it.applyAt(beat) }
}

/** Knobs that a script's params set: a synth's, or a drum channel's effects. */
internal sealed class Sound(private val values: List<Value>) {
    val moves: Boolean = values.any { it is Value.Dynamic }

    /** Works every param out once, so an unknown name or a param that cannot be computed fails now. */
    abstract fun check()

    abstract fun applyAt(beat: Double)

    /** The same knobs, set as [track] of [jam] has them. */
    abstract fun turned(jam: LiveJam, track: LiveTrack): Sound

    protected fun ParamMap.at(beat: Double): Map<String, Float> = mapValues { (_, value) -> value.at(beat) }

    private fun Value.at(beat: Double): Float = when (this) {
        is Value.Fixed -> value.toFloat()
        is Value.Dynamic -> comp.compute(beat).toFloat()
    }

    protected fun FXMap.effects(base: EffectParams, beat: Double, bpm: Double): EffectParams =
        entries.fold(base) { effects, (name, fx) -> EffectNames.apply(effects, name, fx.params.at(beat), bpm) }
}

/**
 * A synth on a track, its knobs where the patch has them but for what the script's params turn,
 * and its channel's effects as the script's effects set them. A param the script stops giving goes
 * back to where the patch has it.
 */
internal class SynthPart private constructor(
    private val played: Played, private val name: String, private val params: ParamMap, private val fxs: FXMap, private val bpm: Double,
) : Sound(params.values + fxs.values.flatMap { it.params.values }) {
    private val instrument = played.instrument
    private val patch = played.patch

    private fun settingAt(beat: Double): SynthSetting {
        var knobs = patch.params()
        for ((name, value) in params.at(beat)) knobs = SynthParamNames.apply(knobs, name, value)
        return SynthSetting(patch.preset(), knobs, fxs.effects(patch.effects(), beat, bpm), patch.delaySync())
    }

    override fun check() {
        settingAt(0.0)
    }

    override fun applyAt(beat: Double) {
        val next = settingAt(beat)
        // a new record only when something moved, so a still param publishes nothing to the audio thread
        if (next != instrument.setting()) instrument.set(next)
    }

    override fun turned(jam: LiveJam, track: LiveTrack) = of(played, name, jam, track)

    companion object {
        /** The knobs of the synth called [name] on [track], [played] by its instrument. */
        fun of(played: Played, name: String, jam: LiveJam, track: LiveTrack): SynthPart {
            val notes = synths(jam, track).getValue(name)
            val params = ParamMap(notes.flatMap { it.params.entries }.reversed().associate { it.key to it.value })
            return SynthPart(played, name, params, merged(track.fxs, notes.map { it.fxs }), jam.bpm)
        }
    }
}

/** A drum track's effects: dry but for what the script's effects turn up. */
internal class DrumPart private constructor(private val channel: DrumChannel, private val fxs: FXMap, private val bpm: Double) :
    Sound(fxs.values.flatMap { it.params.values }) {

    override fun check() {
        fxs.effects(EffectParams.DRY, 0.0, bpm)
    }

    override fun applyAt(beat: Double) {
        val next = fxs.effects(EffectParams.DRY, beat, bpm)
        if (next != channel.params) channel.params = next
    }

    override fun turned(jam: LiveJam, track: LiveTrack) = of(channel, jam, track)

    companion object {
        /** The effects of the drums of [track], heard through [channel]. */
        fun of(channel: DrumChannel, jam: LiveJam, track: LiveTrack) =
            DrumPart(channel, merged(track.fxs, samples(jam, track).map { it.fxs }), jam.bpm)
    }
}

/**
 * The channel a drum track with effects is heard through. It lives as long as the track does, as
 * the engine knows a channel by identity, and its effects are a record published whole, which the
 * audio thread reads on every block.
 */
internal class DrumChannel : EffectSource {
    @Volatile
    var params: EffectParams = EffectParams.DRY

    override fun effects(sampleRate: Int) = SynthEffects(sampleRate) { params }
}
