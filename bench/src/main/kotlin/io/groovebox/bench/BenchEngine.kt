package io.groovebox.bench

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.SampleBank
import io.groovebox.live.LiveJam
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.model.Drum
import io.groovebox.model.MelodyTrack
import io.groovebox.model.Note
import io.groovebox.model.PatternCompiler
import io.groovebox.model.Song
import io.groovebox.model.Track
import io.groovebox.model.Voice
import io.groovebox.session.DemoJam
import io.groovebox.session.EngineSource
import io.groovebox.session.Instrument
import io.groovebox.session.Session
import io.groovebox.session.Sounds
import io.groovebox.synth.PitchSynth
import java.nio.file.Path
import java.util.function.Supplier
import kotlin.math.ceil

/**
 * The bench's own [LiveEngine], until live-engine has a real one: DemoJam plays underneath, so
 * the engine carries a full jam's load as the measurements of 2026-12-21 did, and a published
 * [LiveJam]'s tracks are added on top of it from the next loop on. It plays to the default audio
 * device with the master gain at 0, so nothing is heard but everything is rendered.
 *
 * It maps only what the harness's script needs and nothing of params or effects: a track of
 * samples becomes a drum track (by the start of punkt's sample names), a track of synth notes a
 * melody on one of the box's synths, kept by track name from jam to jam. The tracks loop at the
 * script's length but at DemoJam's tempo, as the first harness did.
 */
class BenchEngine(
    private val buffer: AudioEngine.OutputBuffer = AudioEngine.DEFAULT_OUTPUT_BUFFER,
    private val liveSynths: Boolean = true,
) : LiveEngine {
    private val base: AudioEngine.Jam = Session().also(DemoJam::startIn).jam()
    private val engine = AudioEngine(SampleBank.load(Path.of("no-samples"), AudioEngine.DEFAULT_SAMPLE_RATE))
    private val synths = mutableMapOf<String, PitchSynth>()

    // built when a jam is published, so the audio thread only ever reads a finished one
    @Volatile internal var jam: AudioEngine.Jam = silenced(base.song().tracks(), base.synths())
        private set
    @Volatile private var session: AudioEngine.LiveSession? = null

    override val playing: Boolean get() = session != null

    override fun play() {
        if (session == null) session = engine.playLive(Supplier { jam }, null, buffer)
    }

    override fun stop() {
        session?.close()
        session = null
    }

    // no params are mapped, so there is no knob to turn
    override fun turn(change: (LiveJam) -> LiveJam) = Unit

    override fun publish(jam: LiveJam) {
        val tracks = base.song().tracks().toMutableList()
        val synthsOf = base.synths().toMutableList()
        val length = maxOf(PatternCompiler.totalBeats(base.song()), jam.lengthBeats)
        val repeats = ceil(length / jam.lengthBeats).toInt()

        // A MelodyTrack is played just once, even when it carries drums. Write out the
        // script's repeats here so the audio thread gets a whole loop's worth of notes.
        fun melody(phrase: List<Note>, gain: Float): MelodyTrack {
            val notes = buildList {
                repeat(repeats) { cycle ->
                    val offset = cycle * jam.lengthBeats
                    for (note in phrase) {
                        val beat = offset + note.beat()
                        if (beat < length) {
                            add(if (cycle == 0) note else Note(beat, note.voice(), note.durationBeats(), note.velocity()))
                        }
                    }
                }
            }
            return MelodyTrack(notes, length, gain)
        }

        for (track in jam.tracks.filterNot { it.muted }) {
            val samples = track.notes.filterIsInstance<Sample>()
            val notes = track.notes.filterIsInstance<Synth>()
            if (samples.isNotEmpty()) {
                // a drum track's synth plays nothing, so it shares DemoJam's first rather than
                // bringing a channel of its own
                tracks += melody(samples.map { Note(it.beat, drumOf(it.name), 0.25, amp(it.amp)) }, track.gain)
                synthsOf += base.synths().first()
            }
            if (notes.isNotEmpty()) {
                tracks += melody(notes.map {
                    Note(it.beat, Voice.Pitch(it.midinote.first()), it.duration, amp(it.amp))
                }, track.gain)
                synthsOf += synthFor(track.name, notes.first().name)
            }
        }
        this.jam = silenced(tracks, synthsOf)
    }

    override fun takeNow() {
        session?.takeNow()
    }

    override fun position(): AudioEngine.Position? = session?.position()

    /** Nowhere to be turned from, so always off. */
    override val filter = LiveEngine.FILTER_OFF

    /** Never one: the bench has no script on a screen to light up. */
    override fun heard(): LiveJam? = null

    override fun live(): AudioEngine.LiveSession? = session

    /** The lanes for an engine page; the bench mutes nothing, so neither does this. */
    override val engineSource: EngineSource = object : EngineSource {
        override fun revision(): Any = jam
        override fun lanes() = jam.song().tracks().size
        override fun laneName(lane: Int) = "track ${lane + 1}"
        override fun laneChannels(lane: Int) = 1
        override fun muted(lane: Int) = false
        override fun heard(lane: Int) = true
        override fun setMuted(lane: Int, muted: Boolean) {}
        override fun masterMuted() = true
    }

    private fun silenced(tracks: List<Track>, synths: List<PitchSynth>): AudioEngine.Jam {
        val song = Song(base.song().bpm(), base.song().beatsPerBar(), tracks)
        val channels = base.channels() + List(tracks.size - base.channels().size) { AudioEngine.Jam.HERE }
        return AudioEngine.Jam(song, synths, channels, 0f)
    }

    // one synth per track, kept from jam to jam so its voices and channel carry on, as B's will
    private fun synthFor(track: String, punktName: String): PitchSynth = synths.getOrPut(track) {
        val name = BOX_SYNTHS[punktName] ?: punktName
        // a raw synth renders each note whole, ahead of the audio thread; a live one voice by voice
        if (liveSynths) Instrument.of(name).synth() else Sounds.resolveSynth(name)
    }

    private fun amp(amp: Float) = amp.coerceIn(0f, 1f)

    private fun drumOf(name: String) = when {
        name.startsWith("bd") -> Drum.KICK
        name.startsWith("clap") -> Drum.CLAP
        name.startsWith("hat") -> Drum.CLOSED_HAT
        else -> Drum.SNARE
    }

    private companion object {
        /** punkt's synths the harness's script plays, as the box's. */
        val BOX_SYNTHS = mapOf("tr808" to "sub", "tb303" to "acid")
    }
}
