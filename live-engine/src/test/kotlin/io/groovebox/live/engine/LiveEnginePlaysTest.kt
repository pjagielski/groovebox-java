package io.groovebox.live.engine

import io.groovebox.audio.OfflineEngine
import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.param.Computable
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.synth.LiveNovasawSynth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

/** A jam rendered offline through the bridge and the engine's own renderer, and listened to. */
class LiveEnginePlaysTest {
    private val bpm = 120.0
    // a beat at 120 BPM and 44.1 kHz
    private val beat = 22_050

    @Test
    fun theDrumsAndTheSynthAreHeardWhereTheScriptPutsThem() {
        val follower = JamFollower()
        follower.publish(LiveJam(bpm, 4.0, listOf(
            LiveTrack("drums", listOf(Sample(0.0, 0.25, "bd_haus"), Sample(2.0, 0.25, "claps"))),
            LiveTrack("bass", listOf(Synth(1.0, 0.5, "tb303", TimeVarMidiNote(45)))),
        )))
        val left = OfflineEngine(follower).render(4.0, bpm)

        assertEquals(0.5f, left[0], 1e-6f, "the kick, on the first frame")
        assertEquals(0.5f, left[2 * beat] - left[2 * beat - 1], 0.05f, "the clap on beat 2, over the tail of the bass")
        assertEquals(0.0, rms(left, 100, beat - 100), "nothing between the kick and the bass")
        assertTrue(rms(left, beat + 500, beat + beat / 2) > 0.01, "the acid bass on beat 1")
    }

    @Test
    fun atAMasterGainOfNothingNothingIsHeardWhateverIsPublishedOrTurned() {
        val follower = JamFollower(masterGain = 0f)
        follower.publish(held(cutoff = 250))
        val engine = OfflineEngine(follower)
        val heard = engine.render(3.0, bpm).toMutableList()
        follower.publish(held(cutoff = 6000))
        engine.takeNow()
        follower.turn { jam -> jam.copy(tracks = jam.tracks.map { it.copy(gain = 1.5f) }) }
        follower.engineSource.setMuted(0, true)
        follower.engineSource.setMuted(0, false)
        heard += engine.render(3.0, bpm).toList()
        assertTrue(heard.all { it == 0f }, "the bench plays it to a real device")
    }

    @Test
    fun aParamChangedInTheScriptTurnsTheKnobAtTheLoopBoundaryAndIsHeard() {
        val follower = JamFollower()
        follower.publish(held(cutoff = 250))
        val engine = OfflineEngine(follower)
        val synth = follower.compiled.jam().synthFor(0) as LiveNovasawSynth

        val dark = engine.render(2.0, bpm)
        follower.publish(held(cutoff = 6000))
        engine.render(1.0, bpm)
        assertEquals(250f, synth.params().cutoffHz(), "the loop under way keeps the knob it started with")
        engine.render(1.0, bpm)
        val bright = engine.render(2.0, bpm)

        assertEquals(6000f, synth.params().cutoffHz(), "the next loop turns it")
        assertTrue(synth === follower.compiled.jam().synthFor(0), "the same synth plays on")
        val before = brightness(dark, beat / 2, 2 * beat)
        val after = brightness(bright, beat / 2, 2 * beat)
        assertTrue(after > 2 * before, "a filter opened is heard: $before before, $after after")
    }

    @Test
    fun aComputedParamIsSetAgainAsTheBeatGoesOn() {
        val follower = JamFollower()
        val sweep = Computable { beat -> 200 + 1000 * beat }
        follower.publish(LiveJam(bpm, 4.0, listOf(LiveTrack("lead", listOf(
            Synth(0.0, 4.0, "lead", TimeVarMidiNote(60), params = ParamMap("cutoff" to Value.Dynamic(sweep))))))))
        val engine = OfflineEngine(follower)
        val synth = follower.compiled.jam().synthFor(0) as LiveNovasawSynth

        val heard = mutableSetOf<Float>()
        repeat(8) {
            engine.render(0.25, bpm)
            heard += synth.params().cutoffHz()
        }

        assertTrue(heard.size >= 6, "a new cutoff each sixteenth: $heard")
        assertEquals(2200f, synth.params().cutoffHz(), 300f, "and the one for beat 2")
    }

    @Test
    fun theNewestJamTakenNowBringsItsKnobsAtOnce() {
        val follower = JamFollower()
        follower.publish(held(cutoff = 250))
        val engine = OfflineEngine(follower)
        val synth = follower.compiled.jam().synthFor(0) as LiveNovasawSynth

        engine.render(1.0, bpm)
        follower.publish(held(cutoff = 6000))
        engine.takeNow()

        assertEquals(6000f, synth.params().cutoffHz())
    }

    @Test
    fun theJamThatSoundsIsTheOldOneUntilItsLoopIsOver() {
        val follower = JamFollower()
        val first = held(cutoff = 250)
        val second = held(cutoff = 6000)
        follower.publish(first)
        val engine = OfflineEngine(follower)
        engine.render(2.0, bpm)
        assertSame(first, follower.sounding)

        follower.publish(second)
        engine.render(1.0, bpm)
        assertSame(first, follower.sounding, "the loop under way plays on")
        engine.render(1.5, bpm)
        assertSame(second, follower.sounding)
    }

    @Test
    fun aKnobTurnedIsHeardAtOnceInTheLoopUnderWay() {
        val follower = JamFollower()
        follower.publish(held(cutoff = 250))
        val engine = OfflineEngine(follower)
        val synth = follower.compiled.jam().synthFor(0) as LiveNovasawSynth
        val dark = engine.render(1.0, bpm)

        val turn = KnobTurn("lead", Knob.Param("cutoff"), 250, 6000)
        follower.turn(turn::on)
        assertEquals(6000f, synth.params().cutoffHz(), "with no block rendered since")
        val bright = engine.render(1.0, bpm)
        assertTrue(brightness(bright, 2_000, beat) > 2 * brightness(dark, beat / 2, beat), "the note that was held opens up")
        assertEquals(held(cutoff = 6000), follower.sounding, "the jam that sounds is the turned one")

        assertTrue(synth === follower.compiled.jam().synthFor(0))
    }

    @Test
    fun aLevelTurnedIsHeardAtOnceToo() {
        val follower = JamFollower()
        follower.publish(LiveJam(bpm, 4.0, listOf(LiveTrack("bass", listOf(Synth(0.0, 3.0, "sub", TimeVarMidiNote(45)))))))
        val engine = OfflineEngine(follower)
        val before = rms(engine.render(1.0, bpm), beat / 2, beat)

        follower.turn(KnobTurn("bass", Knob.Gain, 1, 0)::on)
        engine.render(0.25, bpm)
        val after = rms(engine.render(0.25, bpm), 0, beat / 4)
        assertTrue(after < before / 5, "of the note held only the synth's reverb is left: $before before, $after after")
    }

    @Test
    fun aKnobTurnedWhileANewJamWaitsTurnsTheOneThatSoundsAndTheOneThatComes() {
        val follower = JamFollower()
        follower.publish(held(cutoff = 250))
        val engine = OfflineEngine(follower)
        val synth = follower.compiled.jam().synthFor(0) as LiveNovasawSynth
        engine.render(1.0, bpm)
        val longer = LiveJam(bpm, 4.0, listOf(LiveTrack("lead", listOf(
            Synth(0.0, 2.0, "lead", TimeVarMidiNote(57)).addParamsN("cutoff" to 250)))))
        follower.publish(longer)

        val turn = KnobTurn("lead", Knob.Param("cutoff"), 250, 1000)
        follower.turn(turn::on)
        assertEquals(1000f, synth.params().cutoffHz())
        assertEquals(held(cutoff = 1000), follower.sounding)
        engine.render(4.0, bpm)
        assertEquals(turn.on(longer), follower.sounding)
        assertEquals(1000f, synth.params().cutoffHz())
    }

    // one long note of the anthem lead, its filter where the script sets it
    private fun held(cutoff: Int) = LiveJam(bpm, 4.0, listOf(LiveTrack("lead", listOf(
        Synth(0.0, 3.0, "lead", TimeVarMidiNote(57)).addParamsN("cutoff" to cutoff)))))

    private fun rms(left: FloatArray, from: Int, until: Int): Double =
        sqrt((from until until).sumOf { left[it].toDouble() * left[it] } / (until - from))

    // how much of the sound is in its highs: the energy of the step from frame to frame against the whole's
    private fun brightness(left: FloatArray, from: Int, until: Int): Double =
        (from + 1 until until).sumOf { (left[it] - left[it - 1]).toDouble().let { d -> d * d } } /
            (from until until).sumOf { left[it].toDouble() * left[it] }
}
