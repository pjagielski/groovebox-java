package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.EffectSource
import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FX
import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.WithFX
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
import io.groovebox.synth.PianoSynth
import io.groovebox.synth.PitchSynth
import io.groovebox.synth.SynthEffects
import io.groovebox.synth.SynthSetting
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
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
class JamBridge(private val recordings: Recordings = Recordings()) {
    private var instruments = mapOf<PartKey, Played>()
    private var players = mapOf<String, RecordingSynth>()
    private var drumChannels = mapOf<ChannelKey, DrumChannel>()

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
        val keptChannels = mutableMapOf<ChannelKey, DrumChannel>()
        val keptPlayers = mutableMapOf<String, RecordingSynth>()
        val shelf = recordings.of(jam.sounds)
        val lanes = jam.tracks.map { track -> lane(jam, track, repeats, shelf, keptInstruments, keptChannels, keptPlayers) }
        val compiled = CompiledJam(jam, jam.lengthBeats * repeats, lanes)
        // every param and effect worked out once, so a name that is wrong fails now, not on a beat
        compiled.parts.forEach { it.check() }
        compiled.master.at(0.0)
        instruments = keptInstruments
        drumChannels = keptChannels
        players = keptPlayers
        return compiled
    }

    private fun lane(
        jam: LiveJam, track: LiveTrack, repeats: Int, shelf: Recordings.Shelf,
        keptInstruments: MutableMap<PartKey, Played>, keptChannels: MutableMap<ChannelKey, DrumChannel>,
        keptPlayers: MutableMap<String, RecordingSynth>,
    ): Lane {
        val parts = mutableListOf<LanePart>()
        val others = track.notes.filter { it !is Sample && it !is Synth && it !is Loop }
        require(others.isEmpty()) { "The engine cannot play a ${others.first()::class.simpleName} on track \"${track.name}\"" }

        fun channel(of: SoundKey?) = ChannelKey(track.name, of).let { key -> (drumChannels[key] ?: DrumChannel()).also { keptChannels[key] = it } }

        // a sound with effects of its own is heard through a channel of its own, so the drive on a
        // loop is not on the kick beside it; the others share the track's, if it has any
        val struck = struck(jam, track)
        val alone = struck.filter { merged(FXMap(), listOf(effectsOf(it))).isNotEmpty() }.map(::soundOf).toSet()
        for ((sound, notes) in struck.groupBy { note -> soundOf(note).takeIf { it in alone } }) {
            val heard = { jam: LiveJam, now: LiveTrack -> merged(now.fxs, struck(jam, now).filter { sound != null && soundOf(it) == sound }.map(::effectsOf)) }
            val channel = if (heard(jam, track).isEmpty()) null else channel(sound)
            parts += struckParts(jam, track, notes, repeats, shelf, channel, channel?.let { ChannelPart(it, heard, jam, track) }, keptPlayers)
        }

        for ((name, played) in synths(jam, track)) {
            val notes = unrolled(jam, played, repeats) { note, beat, bar ->
                val pitch = note.midinote.compute(bar) ?: return@unrolled emptyList()
                require(pitch in 0..127) { "Note $pitch of synth \"${note.name}\" on track \"${track.name}\" is not a MIDI note, 0 to 127" }
                val held = positive(note.duration, SHORTEST_BEATS)
                chopped(chop(track, note), beat, held).map { (at, length) ->
                    Note(at, Voice.Pitch(pitch), length, velocity(note.amp))
                }
            }
            if (name == SynthNames.PIANO) {
                val channel = channel(SoundKey(SoundKind.PIANO, name))
                parts += LanePart(notes, PIANO, channel, ChannelPart(channel, ::pianosEffects, jam, track))
            } else {
                val key = PartKey(track.name, name)
                val synth = instruments[key] ?: Played(Instrument.of(SynthNames.boxName(name)))
                keptInstruments[key] = synth
                parts += LanePart(notes, synth.instrument.synth(), null, SynthPart.of(synth, name, jam, track))
            }
        }

        // a track with nothing to play still has its lane, which is one silent track of the song
        if (parts.isEmpty()) parts += LanePart(emptyList(), SILENT, null, null)
        return Lane(track.name, level(track), track.muted, parts)
    }

    /** The [struck] of a track heard through one [channel], set by [sound]: a part for the kit's drums and one for the recordings. */
    private fun struckParts(
        jam: LiveJam, track: LiveTrack, struck: List<io.groovebox.live.pattern.Note>, repeats: Int, shelf: Recordings.Shelf,
        channel: DrumChannel?, sound: Sound?, keptPlayers: MutableMap<String, RecordingSynth>,
    ): List<LanePart> {
        val parts = mutableListOf<LanePart>()
        val pieces = struck.mapNotNull { note -> piece(track, note, shelf)?.let { note to it } }.toMap()
        val drums = struck.filterIsInstance<Sample>().filter { it !in pieces }
        if (drums.isNotEmpty()) {
            val notes = unrolled(jam, drums, repeats) { sample, beat, _ ->
                require(chop(track, sample) == 0f) { "Only a recording is chopped, and \"${sample.name}\" on track \"${track.name}\" is a drum of the kit" }
                listOf(Note(beat, DrumNames.drum(sample.name), positive(sample.duration, DRUM_BEATS), velocity(sample.amp)))
            }
            parts += LanePart(notes, SILENT, channel, sound)
        }
        if (pieces.isNotEmpty()) {
            val (player, keys) = player(track, pieces.values.toSet(), keptPlayers)
            val notes = unrolled(jam, struck.filter { it in pieces }, repeats) { note, beat, _ ->
                val piece = pieces.getValue(note)
                listOf(Note(beat, Voice.Pitch(keys.getValue(piece)), piece.beats, velocity(note.amp / piece.boost)))
            }
            // the channel is set once, by whichever part comes first
            parts += LanePart(notes, player, channel, sound.takeIf { parts.isEmpty() })
        }
        return parts
    }

    /**
     * The notes of every pass of an unrolled loop, each made by [make] at its beat in the engine's
     * loop and for its bar counted from the start of playing, which is what a pitch that changes
     * from bar to bar is chosen by.
     */
    private fun <N : io.groovebox.live.pattern.Note> unrolled(
        jam: LiveJam, notes: List<N>, repeats: Int, make: (N, Double, Int) -> List<Note>,
    ): List<Note> = (0 until repeats).flatMap { pass ->
        notes.flatMap { note ->
            val beat = pass * jam.lengthBeats + note.beat
            make(note, beat, floor(beat / jam.beatsPerBar + EPSILON).toInt())
        }
    }.sortedBy { it.beat() }

    /** What [note] plays of a recording, read now so that a file that cannot be is an error of the script; null for a drum. */
    private fun piece(track: LiveTrack, note: io.groovebox.live.pattern.Note, shelf: Recordings.Shelf): Piece? {
        val recording: Recording
        var beats = note.duration
        var start = 0.0
        when (note) {
            is Sample -> recording = shelf.sample(note.name) ?: return null
            is Loop -> {
                recording = shelf.loop(note.name)
                beats = note.beats.toDouble()
                start = note.startBeat.toDouble()
                require(beats > 0) { "Loop \"${note.name}\" on track \"${track.name}\" is played for $beats beats" }
                require(start >= 0) { "Loop \"${note.name}\" on track \"${track.name}\" starts at beat $start of it" }
            }
            else -> return null
        }
        recording.audio()
        // over 1 the level goes into the piece, as a velocity ends there
        return Piece(recording, positive(beats, DRUM_BEATS), start, maxOf(1f, note.amp), chop(track, note))
    }

    /**
     * The player of the recordings of [track], the one it had unless it has no keys left, and the key
     * of each of [pieces]; it is put in [kept].
     */
    private fun player(track: LiveTrack, pieces: Set<Piece>, kept: MutableMap<String, RecordingSynth>): Pair<RecordingSynth, Map<Piece, Int>> {
        (kept[track.name] ?: players[track.name])?.let { had ->
            had.keys(pieces)?.let {
                kept[track.name] = had
                return had to it
            }
        }
        val new = RecordingSynth()
        kept[track.name] = new
        val keys = requireNotNull(new.keys(pieces)) {
            "Track \"${track.name}\" plays ${pieces.size} different pieces of recordings, and ${RecordingSynth.KEYS} is the most"
        }
        return new to keys
    }

    private companion object {
        /** How long a drum note is held when the script gives it no length: the whole hit sounds anyway. */
        const val DRUM_BEATS = 0.25
        const val SHORTEST_BEATS = 1.0 / 64
        /** The most passes a loop is unrolled to, so a pitch's cycle of bars plays through. */
        const val MAX_REPEATS = 64
        const val EPSILON = 1e-9

        val SILENT = PitchSynth { _, _, _ -> throw IllegalStateException("a drum track has no synth to render") }

        /** It has no knobs, so every track's piano is the one, and a note rendered for one is there for all. */
        val PIANO = PianoSynth()

        fun positive(beats: Double, otherwise: Double) = if (beats > 0.0) beats else otherwise

        /**
         * A note at [beat] held for [length] beats as a gate open for the first half of each of [times]
         * turns a beat lets it through: a note for each time it opens, or the one if it is not chopped.
         * A synth's gate is its key, so each piece is struck again rather than let back in.
         */
        fun chopped(times: Float, beat: Double, length: Double): List<Pair<Double, Double>> {
            if (times == 0f) return listOf(beat to length)
            val turn = 1.0 / times
            return (0 until ceil(length / turn - EPSILON).toInt().coerceAtLeast(1)).map { i ->
                val from = i * turn
                beat + from to minOf(turn / 2, length - from)
            }
        }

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

/** The samples and loops of [track] that are in the loop of [jam], which are the ones played. */
private fun struck(jam: LiveJam, track: LiveTrack): List<io.groovebox.live.pattern.Note> =
    track.notes.filter { (it is Sample || it is Loop) && inLoop(jam, it.beat) }

private fun effectsOf(note: io.groovebox.live.pattern.Note): FXMap = (note as? WithFX<*>)?.fxs ?: FXMap()

/** What a sample or a loop is known by from jam to jam. */
private fun soundOf(note: io.groovebox.live.pattern.Note): SoundKey = when (note) {
    is Sample -> SoundKey(SoundKind.SAMPLE, note.name.lowercase(Locale.ROOT))
    is Loop -> SoundKey(SoundKind.LOOP, note.name.lowercase(Locale.ROOT))
    else -> throw IllegalArgumentException("A ${note::class.simpleName} is not struck")
}

/** The effects of the piano of [track]: the track's, its notes', and its pan, the one param it has. */
private fun pianosEffects(jam: LiveJam, track: LiveTrack): FXMap {
    val notes = synths(jam, track)[SynthNames.PIANO].orEmpty()
    val params = ParamMap(notes.flatMap { it.params.entries }.reversed().associate { it.key to it.value })
    val unknown = params.keys - "pan"
    require(unknown.isEmpty()) {
        "The piano has no param ${unknown.joinToString()}, only pan: its tone is its track's, with lpf(…) or hpf(…)"
    }
    val fxs = merged(track.fxs, notes.map { it.fxs })
    val pan = params["pan"] ?: return fxs
    return if ("pan" in fxs) fxs else FXMap(fxs.fxMap + ("pan" to FX("pan", "pos" to pan)))
}

/** How many times a beat [note] is gated, by a `chop` of its own or else its track's, or 0; one that moves is taken at the note's beat. */
private fun chop(track: LiveTrack, note: io.groovebox.live.pattern.Note): Float {
    val fx = effectsOf(note)[EffectNames.CHOP] ?: track.fxs[EffectNames.CHOP] ?: return 0f
    return EffectNames.chop(fx.params.at(note.beat))
}

private fun Value.at(beat: Double): Float = when (this) {
    is Value.Fixed -> value.toFloat()
    is Value.Dynamic -> comp.compute(beat).toFloat()
}

/**
 * The numbers of these params at [beat]. One that is no number is refused, as an effect that was
 * given it once would be silent for good: it stays in the filter and in the echoes.
 */
private fun Map<String, Value>.at(beat: Double): Map<String, Float> = mapValues { (name, value) ->
    value.at(beat).also { require(it.isFinite()) { "The param $name is $it at beat $beat, which is no number to set it to" } }
}

/** The notes of each of the synths of [track] in the loop of [jam], by the synth's name in lower case. */
private fun synths(jam: LiveJam, track: LiveTrack): Map<String, List<Synth>> =
    track.notes.filterIsInstance<Synth>().filter { inLoop(jam, it.beat) }.groupBy { it.name.lowercase(Locale.ROOT) }

private fun inLoop(jam: LiveJam, beat: Double) = beat >= 0.0 && beat < jam.lengthBeats

private fun level(track: LiveTrack) = track.gain.coerceIn(0f, MixGain.MAX)

/** The track's effects with those of its notes, the first to set a param keeping it, but for `chop`, which is each note's. */
private fun merged(track: FXMap, notes: List<FXMap>): FXMap {
    var merged = track.fxMap
    for (fxs in notes) {
        for ((name, fx) in fxs) {
            val before = merged[name]
            merged = merged + (name to (before?.copy(params = ParamMap(fx.params.paramMap + before.params.paramMap)) ?: fx))
        }
    }
    return FXMap(merged - EffectNames.CHOP)
}

/** A synth on a track: the track's name and the synth's name as the script wrote it. */
internal data class PartKey(val track: String, val synth: String)

/** What makes a sound heard through a [DrumChannel]: a drum or a recording struck, a loop, or the piano. */
internal enum class SoundKind { SAMPLE, LOOP, PIANO }

/** A sound by its kind and its name, as a loop may be called what a sample or the piano is. */
internal data class SoundKey(val kind: SoundKind, val name: String)

/** A channel by its track and the [sound] it is for, or null for the one the track's other sounds share. */
internal data class ChannelKey(val track: String, val sound: SoundKey?)

/**
 * The instrument a track's synth is played by, and its patch as it came, which every set of a
 * script's params starts from: an instrument outlives the jams that turn it.
 */
internal class Played(val instrument: Instrument) {
    val patch: SynthSetting = instrument.setting()
}

/**
 * One of a [LiveJam]'s tracks as the engine plays it: a song track for its drums, one for its
 * recordings and one for each synth it plays, in that order.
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
    internal val master: MasterPart = MasterPart(source),
    /** Whether a param of it had to be stopped, after which none is asked again: it is the same however its knobs are turned. */
    internal val endless: AtomicBoolean = AtomicBoolean(),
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
        return AudioEngine.Jam(song, synths, listOf(AudioEngine.Jam.HERE), 1f, master.fills)
    }

    /**
     * This jam with its knobs as [turned] has them, which is its own source with nothing but knobs
     * turned. It plays the same notes on the same synths, so the engine that is playing this one is
     * playing that one too.
     */
    fun turned(turned: LiveJam) =
        CompiledJam(turned, lengthBeats, lanes.zip(turned.tracks) { lane, track -> lane.turned(turned, track) }, songs, MasterPart(turned, master.fills), endless)

    /** Whether [song] is one this jam was handed to the engine as. */
    fun plays(song: Song?): Boolean = song != null && song in songs

    /**
     * Sets every knob as the script's params have it at [beat], counted from the start of playing. A
     * param that fails leaves its sound as it was and the others are set all the same; the first
     * failure is thrown at the end.
     */
    fun applyAt(beat: Double) {
        val failures = parts.mapNotNull { runCatching { it.applyAt(beat) }.exceptionOrNull() }
        failures.firstOrNull()?.let { throw it }
    }
}

/** Knobs that a script's params set: a synth's, or a drum channel's effects. */
internal sealed class Sound(private val values: List<Value>) {
    val moves: Boolean = values.any { it is Value.Dynamic }

    /** Works every param out once, so an unknown name or a param that cannot be computed fails now. */
    abstract fun check()

    abstract fun applyAt(beat: Double)

    /** The same knobs, set as [track] of [jam] has them. */
    abstract fun turned(jam: LiveJam, track: LiveTrack): Sound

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
        var channel = patch.effects()
        for ((name, value) in params.at(beat)) {
            // punkt's synths each had a pan, and here it is their channel's
            if (name == PAN) channel = channel.withPan(value) else knobs = SynthParamNames.apply(knobs, name, value)
        }
        return SynthSetting(patch.preset(), knobs, fxs.effects(channel, beat, bpm), patch.delaySync())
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
        private const val PAN = "pan"

        /** The knobs of the synth called [name] on [track], [played] by its instrument. */
        fun of(played: Played, name: String, jam: LiveJam, track: LiveTrack): SynthPart {
            val notes = synths(jam, track).getValue(name)
            val params = ParamMap(notes.flatMap { it.params.entries }.reversed().associate { it.key to it.value })
            return SynthPart(played, name, params, merged(track.fxs, notes.map { it.fxs }), jam.bpm)
        }
    }
}

/**
 * The effects of a [channel] that a track's drums, recordings or piano are heard through: dry but for
 * what the script's effects turn up, which [heard] finds in a track.
 */
internal class ChannelPart private constructor(
    private val channel: DrumChannel, private val heard: (LiveJam, LiveTrack) -> FXMap, private val fxs: FXMap, private val bpm: Double,
) : Sound(fxs.values.flatMap { it.params.values }) {
    constructor(channel: DrumChannel, heard: (LiveJam, LiveTrack) -> FXMap, jam: LiveJam, track: LiveTrack) :
        this(channel, heard, heard(jam, track), jam.bpm)

    override fun check() {
        fxs.effects(EffectParams.DRY, 0.0, bpm)
    }

    override fun applyAt(beat: Double) {
        val next = fxs.effects(EffectParams.DRY, beat, bpm)
        if (next != channel.params) channel.params = next
    }

    override fun turned(jam: LiveJam, track: LiveTrack) = ChannelPart(channel, heard, jam, track)
}

/**
 * The channel that sounds with no channel of their own, a track's drums, its recordings or its piano,
 * are heard through. It lives as long as the track plays them, as the engine knows a channel by identity, and its effects are a record published whole, which the
 * audio thread reads on every block.
 */
internal class DrumChannel : EffectSource {
    @Volatile
    var params: EffectParams = EffectParams.DRY

    override fun effects(sampleRate: Int) = SynthEffects(sampleRate) { params }
}
