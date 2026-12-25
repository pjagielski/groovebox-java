package io.groovebox.live.engine

import io.groovebox.audio.OfflineEngine
import io.groovebox.live.JamBuilder
import io.groovebox.live.LiveJam
import io.groovebox.live.fx.chop
import io.groovebox.live.fx.lpf
import io.groovebox.live.fx.waveDist
import io.groovebox.live.jam
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.amp
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.loop
import io.groovebox.live.pattern.phrase
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import io.groovebox.live.pattern.synth
import io.groovebox.model.Drum
import io.groovebox.model.MelodyTrack
import io.groovebox.model.Voice
import io.groovebox.synth.EffectParams
import io.groovebox.synth.Saturation
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

/** Samples and loops from a script's own folders, rendered offline and listened to. */
class RecordingsTest {
    @TempDir
    lateinit var home: Path

    // a beat at 120 BPM and 44.1 kHz
    private val beat = 22_050

    @BeforeEach
    fun record() {
        // four beats at 60 BPM, each at a level of its own: 0.1, 0.2, 0.3 and 0.4
        write("mine/loops/60_4_steps.wav", FloatArray(4 * 44_100) { 0.1f * (1 + it / 44_100) })
        // a sample of half a second
        write("mine/samples/bd.wav", FloatArray(beat) { 0.3f })
        write("other/samples/bd.wav", FloatArray(beat) { 0.1f })
        write("other/samples/devs.wav", FloatArray(beat) { 0.2f })
    }

    @Test
    fun aLoopIsStretchedToTheJamsBeatsFromTheBeatItIsToStartAt() {
        val left = render(4.0, steady { + cycle(4).loop("steps", 4) })
        assertEquals(listOf(0.1f, 0.2f, 0.3f), (0..2).map { level(left, it + 0.5) }, "a beat of the file on each of the jam's")
        assertEquals(0.4f, level(left, 3.3))
        assertEquals(0.0f, level(left, 3.999), "faded out at its end")

        val half = render(4.0, steady { + cycle(4).loop("steps", 2, startBeat = 2, at = 1.0) })
        assertEquals(listOf(0f, 0.3f, 0.4f, 0f), listOf(0.5, 1.5, 2.3, 3.5).map { level(half, it) })
    }

    @Test
    fun aRecordedKickDucksWhatTheKitsWouldAndNoOtherSampleDoes() {
        fun under(name: String) = render(4.0, steady {
            sounds("other")
            track("bed") {
                + cycle(4).loop("steps", 4)
                fx("duck", "depth" to 0.8, "millis" to 400)
            }
            // all but silent, so that what is heard is the bed
            track("beat") {
                gain = 0.001
                + cycle(4).sample(name, at = 1.0)
            }
        })
        assertEquals(0.04f, level(under("bd"), 1.02), 0.01f, "down by its depth as the kick lands")
        assertEquals(0.2f, level(under("bd"), 1.95), 0.01f, "and back up")
        assertEquals(0.2f, level(under("devs"), 1.02), 0.01f)
    }

    @Test
    fun aLoopLongerThanTheJamRingsOnUnderTheNextPassOfIt() {
        val left = render(4.0, steady(beats = 2) { + cycle(4).loop("steps", 4) })
        assertEquals(0.1f, level(left, 0.5))
        assertEquals(0.1f + 0.3f, level(left, 2.5), 1e-3f, "its third beat under the first beat again")
    }

    @Test
    fun aSampleIsTheScriptsOwnFileBeforeItIsADrumAndTheFirstFolderHasIt() {
        val left = render(4.0, steady {
            sounds("other")
            + repeat(2).sample("bd")
            + repeat(2).sample("devs", at = 1.0)
        })
        assertEquals(listOf(0.3f, 0.2f), listOf(0.5, 1.5).map { level(left, it) }, "mine is named first")

        val drums = bridge().compile(jam { + repeat(1).sample("bd"); + repeat(1).sample(kick) })
        assertEquals(setOf(Drum.KICK), drums.jam().song().tracks().flatMap { (it as MelodyTrack).notes() }.map { it.voice() }.toSet())
    }

    @Test
    fun aLevelOverOneIsHeard() {
        val left = render(2.0, steady { + repeat(2).sample("bd").amp(2) })
        assertEquals(0.6f, level(left, 0.5))
    }

    @Test
    fun aRecordingIsGatedAsOftenAsItIsChopped() {
        val left = render(4.0, steady { + cycle(4).loop("steps", 4).chop(2) })
        assertEquals(listOf(0.1f, 0f, 0.1f, 0f, 0.2f, 0f), listOf(0.1, 0.3, 0.6, 0.8, 1.1, 1.3).map { level(left, it) })
    }

    @Test
    fun aSynthsNoteChoppedIsANoteForEachTimeTheGateOpens() {
        val chopped = bridge().compile(jam(beats = 4) { + sequenceOf(Synth(1.0, 2.25, "sub", TimeVarMidiNote(40))).chop(1) })
        val notes = (chopped.jam().song().tracks().single() as MelodyTrack).notes()
        assertEquals(listOf(1.0 to 0.5, 2.0 to 0.5, 3.0 to 0.25), notes.map { it.beat() to it.durationBeats() })

        // chopped once in two beats, a note of half a beat is over before the gate shuts
        val whole = bridge().compile(jam(beats = 4) { + sequenceOf(Synth(1.0, 0.5, "sub", TimeVarMidiNote(40))).chop(0.5) })
        assertEquals(listOf(1.0 to 0.5), (whole.jam().song().tracks().single() as MelodyTrack).notes().map { it.beat() to it.durationBeats() })
    }

    @Test
    fun theEffectsOnALoopAreItsOwnAndNotTheKicksBesideIt() {
        val compiled = bridge().compile(steady {
            track("beat") {
                + cycle(4).loop("steps", 4).waveDist(0.4)
                + repeat(1).sample(kick)
            }
        })
        compiled.applyAt(0.0)
        val tracks = compiled.jam().song().tracks().map { it as MelodyTrack }
        assertEquals(2, tracks.size)
        val (drums, loops) = tracks.partition { track -> track.notes().any { it.voice() is Drum } }
        assertNull(drums.single().channel())
        val effects = (loops.single().channel() as DrumChannel).params
        assertEquals(Saturation.FOLD to 0.4f, effects.shape() to effects.drive())
    }

    @Test
    fun theEffectsOfATrackAreOnAllOfItAndASoundWithNoneOfItsOwnSharesItsChannel() {
        val compiled = bridge().compile(steady {
            track("beat") {
                hpf(300)
                + cycle(4).loop("steps", 4).waveDist(0.4)
                + repeat(1).sample(kick)
                + repeat(1).sample("bd")
            }
        })
        compiled.applyAt(0.0)
        val channels = compiled.jam().song().tracks().map { (it as MelodyTrack).channel() as DrumChannel }
        assertEquals(2, channels.toSet().size)
        assertEquals(setOf(300f), channels.map { it.params.filterCutoffHz() }.toSet())
        assertEquals(setOf(0f, 0.4f), channels.map { it.params.drive() }.toSet())
    }

    @Test
    fun aPieceKeepsItsKeyFromJamToJamSoItIsNotRenderedAgain() {
        val bridge = bridge()
        val first = bridge.compile(steady { track("a") { + cycle(4).loop("steps", 4) } }).jam()
        val second = bridge.compile(steady { track("a") { + cycle(4).loop("steps", 2, startBeat = 1); + cycle(4).loop("steps", 4) } }).jam()
        assertSame(first.synthFor(0), second.synthFor(0))
        fun keys(jam: io.groovebox.audio.AudioEngine.Jam) = (jam.song().tracks()[0] as MelodyTrack).notes().map { (it.voice() as Voice.Pitch).midiNote() }
        assertEquals(listOf(0), keys(first))
        assertEquals(setOf(0, 1), keys(second).toSet())
    }

    @Test
    fun whatCannotBePlayedIsAnErrorOfTheScriptThatSaysWhy() {
        assertRefused("steps") { + cycle(4).loop("stepz", 4) }
        assertRefused("devs") { sounds("other"); + repeat(1).sample("dev") }
        assertRefused("nowhere") { sounds("nowhere") }
        assertRefused("drum of the kit") { + repeat(1).sample(kick).chop(2) }
        assertRefused("not 0.0") { + repeat(1).sample("bd").chop(0) }
        Files.writeString(home.resolve("mine/loops/90_4_broken.wav"), "not a sound")
        assertRefused("broken") { + cycle(4).loop("broken", 4) }
    }

    @Test
    fun aFileSavedOverIsReadAgain() {
        val bridge = bridge()
        val script = steady { track("a") { + cycle(4).sample("bd") } }
        val before = bridge.compile(script).jam()
        assertEquals(beat, before.synthFor(0).render(0, beat, 44_100).frameCount())

        write("mine/samples/bd.wav", FloatArray(1000) { 0.3f })
        Files.setLastModifiedTime(home.resolve("mine/samples/bd.wav"), java.nio.file.attribute.FileTime.fromMillis(1_000_000))
        val after = bridge.compile(script).jam()
        val key = ((after.song().tracks()[0] as MelodyTrack).notes()[0].voice() as Voice.Pitch).midiNote()
        assertEquals(1000, after.synthFor(0).render(key, beat, 44_100).frameCount())
    }

    @Test
    fun soundsOfOneNameAndOfDifferentKindsHaveEffectsOfTheirOwn() {
        write("mine/loops/60_4_piano.wav", FloatArray(4 * 44_100) { 0.1f })
        write("mine/samples/piano.wav", FloatArray(beat) { 0.1f })
        val bridge = bridge()
        fun compiled() = bridge.compile(steady {
            track("a") {
                + cycle(4).loop("piano", 4).lpf(400)
                + repeat(1).sample("piano").lpf(900)
                + repeat(1).phrase().synth("piano")
            }
        }).also { it.applyAt(0.0) }
        val first = compiled()
        // from the second on the channels are those the first had
        val again = compiled()

        fun channels(jam: CompiledJam) = jam.jam().song().tracks().map { (it as MelodyTrack).channel() as DrumChannel }
        assertEquals(channels(first), channels(again), "kept from jam to jam")
        assertEquals(setOf(400f, 900f, EffectParams.DRY.filterCutoffHz()), channels(again).map { it.params.filterCutoffHz() }.toSet())
    }

    private fun assertRefused(told: String, script: JamBuilder.() -> Unit) {
        val refused = assertThrows<IllegalArgumentException> { bridge().compile(steady(body = script)) }
        assertTrue(told in refused.message!!, refused.message)
    }

    private fun bridge() = JamBridge(Recordings(home))

    private fun steady(beats: Int = 4, body: JamBuilder.() -> Unit): LiveJam = jam(bpm = 120, beats = beats) {
        sounds("mine")
        body()
    }

    private fun render(beats: Double, jam: LiveJam): FloatArray {
        val follower = JamFollower(recordings = Recordings(home))
        follower.publish(jam)
        return OfflineEngine(follower).render(beats, 120.0)
    }

    // to a thousandth, as the files are 16 bits
    private fun level(left: FloatArray, at: Double) = Math.round(left[(at * beat).toInt()] * 1000) / 1000f

    private fun write(name: String, audio: FloatArray) {
        val bytes = ByteBuffer.allocate(audio.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        audio.forEach { bytes.putShort(Math.round(it * 32768).toShort()) }
        val file = home.resolve(name)
        Files.createDirectories(file.parent)
        AudioInputStream(ByteArrayInputStream(bytes.array()), AudioFormat(44_100f, 16, 1, true, false), audio.size.toLong()).use {
            AudioSystem.write(it, AudioFileFormat.Type.WAVE, file.toFile())
        }
    }
}
