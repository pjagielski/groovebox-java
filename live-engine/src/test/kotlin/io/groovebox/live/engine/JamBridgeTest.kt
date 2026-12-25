package io.groovebox.live.engine

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.FX
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.model.Drum
import io.groovebox.model.MelodyTrack
import io.groovebox.model.Voice
import io.groovebox.synth.ChannelFilter
import io.groovebox.synth.LiveNovasawSynth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JamBridgeTest {
    @Test
    fun punktsSynthsArePlayedByTheBoxsPatchesAndAnUnknownOneListsTheKnown() {
        assertEquals("acid", SynthNames.boxName("tb303"))
        assertEquals("anthem", SynthNames.boxName("lead"))
        assertEquals("sub", SynthNames.boxName("tr808"))
        assertEquals("pluck", SynthNames.boxName("Pluck"))

        val failure = assertThrows<IllegalArgumentException> { SynthNames.boxName("moog") }
        assertTrue("moog" in failure.message!! && "acid" in failure.message!! && "tb303" in failure.message!!, failure.message)
    }

    @Test
    fun aSampleIsADrumByTheBoxsNameOrByPunktsStem() {
        assertEquals(Drum.KICK, DrumNames.drum("bd_haus"))
        assertEquals(Drum.CLAP, DrumNames.drum("claps"))
        assertEquals(Drum.CLOSED_HAT, DrumNames.drum("hat_2"))
        assertEquals(Drum.OPEN_HAT, DrumNames.drum("oh_1"))
        assertEquals(Drum.CLOSED_HAT, DrumNames.drum("closedHat"))
        assertEquals(Drum.FAT_KICK, DrumNames.drum("FAT_KICK"))

        val failure = assertThrows<IllegalArgumentException> { DrumNames.drum("chop") }
        assertTrue("kick" in failure.message!! && "bd_*" in failure.message!!, failure.message)
    }

    @Test
    fun aTracksSynthIsKeptFromJamToJamAndANewNameGetsANewOne() {
        val bridge = JamBridge()
        val first = bridge.compile(jam(LiveTrack("bass", listOf(synth("tb303")))))
        val second = bridge.compile(jam(LiveTrack("bass", listOf(synth("tb303", 50)))))
        val third = bridge.compile(jam(LiveTrack("bass", listOf(synth("tr808")))))

        assertSame(first.jam().synthFor(0), second.jam().synthFor(0))
        assertNotSame(second.jam().synthFor(0), third.jam().synthFor(0))
    }

    @Test
    fun thePianoIsStruckThroughTheEffectsOfItsTrackAndHasNoKnobButPan() {
        val bridge = JamBridge()
        val pan = Value.Fixed(0.25)
        val note = synth("Piano").addParams("pan" to pan)
        val lpf = FXMap("lpf" to FX("lpf", "cutoff" to Value.Fixed(900)))
        val compiled = bridge.compile(jam(LiveTrack("keys", listOf(note), fxs = lpf), LiveTrack("more", listOf(synth("piano")))))
        compiled.applyAt(0.0)

        val (keys, more) = compiled.jam().song().tracks().map { (it as MelodyTrack).channel() as DrumChannel }
        assertEquals(900f to 0.25f, keys.params.let { it.filterCutoffHz() to it.pan() })
        assertEquals(io.groovebox.synth.EffectParams.DRY, more.params)
        assertSame(compiled.jam().synthFor(0), compiled.jam().synthFor(1))

        val refused = assertThrows<IllegalArgumentException> { bridge.compile(jam(LiveTrack("keys", listOf(synth("piano").addParamsN("cutoff" to 1))))) }
        assertTrue("lpf" in refused.message!!, refused.message)
    }

    @Test
    fun aJamThatCannotBePlayedFailsAndLeavesTheSynthsAsTheyWere() {
        val bridge = JamBridge()
        val first = bridge.compile(jam(LiveTrack("bass", listOf(synth("tb303")))))

        val unknown = assertThrows<IllegalArgumentException> {
            bridge.compile(jam(LiveTrack("bass", listOf(synth("tb303").addParamsN("wobble" to 1)))))
        }
        assertTrue("cutoff" in unknown.message!!, unknown.message)
        assertThrows<IllegalArgumentException> { bridge.compile(jam(LiveTrack("bass", listOf(Loop(0.0, "amen", 4))))) }
        assertThrows<IllegalArgumentException> { bridge.compile(jam(LiveTrack("a", emptyList()), LiveTrack("a", emptyList()))) }

        val again = bridge.compile(jam(LiveTrack("bass", listOf(synth("tb303")))))
        assertSame(first.jam().synthFor(0), again.jam().synthFor(0))
    }

    @Test
    fun aPitchThatChangesFromBarToBarUnrollsTheLoopUntilItComesRound() {
        val compiled = JamBridge().compile(LiveJam(120.0, 4.0, listOf(
            LiveTrack("chords", listOf(Synth(0.0, 1.0, "pad", TimeVarMidiNote(60, 64, 67, 64)))))))

        assertEquals(16.0, compiled.lengthBeats)
        val notes = (compiled.jam().song().tracks()[0] as MelodyTrack).notes()
        assertEquals(listOf(0.0, 4.0, 8.0, 12.0), notes.map { it.beat() })
        assertEquals(listOf(60, 64, 67, 64), notes.map { (it.voice() as Voice.Pitch).midiNote() })
    }

    @Test
    fun aTracksDrumsAndEachOfItsSynthsAreChannelsOfOneLane() {
        val compiled = JamBridge().compile(jam(
            LiveTrack("all", listOf(Sample(0.0, 0.0, "kick"), synth("tb303"), synth("lead"))),
            LiveTrack("empty", emptyList())))

        assertEquals(listOf("all", "empty"), compiled.lanes.map { it.name })
        assertEquals(listOf(3, 1), compiled.lanes.map { it.channels })
        assertEquals(4, compiled.jam().song().tracks().size)
    }

    @Test
    fun aTracksEffectsTurnItsSynthsChannelAndItsDrumsGetAChannelOnlyWithEffects() {
        val lpf = FXMap("lpf" to FX("lpf", "cutoff" to Value.Fixed(500)))
        val delay = FXMap("delay" to FX("delay", "echo" to Value.Fixed(1), "mix" to Value.Fixed(0.5)))
        val compiled = JamBridge().compile(jam(
            LiveTrack("lead", listOf(synth("lead")), fxs = lpf),
            LiveTrack("dry", listOf(Sample(0.0, 0.0, "kick"))),
            LiveTrack("wet", listOf(Sample(0.0, 0.0, "kick")), fxs = delay)))
        compiled.applyAt(0.0)

        val effects = (compiled.jam().synthFor(0) as LiveNovasawSynth).effectParams()
        assertEquals(ChannelFilter.TWO_POLE, effects.filter())
        assertEquals(500f, effects.filterCutoffHz())
        val tracks = compiled.jam().song().tracks().map { it as MelodyTrack }
        assertNull(tracks[1].channel())
        val wet = (tracks[2].channel() as DrumChannel).params
        assertEquals(500f, wet.delayMillis(), "a beat at 120 BPM")
        assertEquals(0.5f, wet.delayMix())
    }

    @Test
    fun theEnginePageMutesALaneByNameUntilItIsLetBackIn() {
        val follower = JamFollower()
        follower.publish(jam(LiveTrack("drums", listOf(Sample(0.0, 0.0, "kick"))), LiveTrack("bass", listOf(synth("sub")))))
        val before = follower.engineSource.revision()

        follower.engineSource.setMuted(1, true)
        assertNotSame(before, follower.engineSource.revision())
        assertEquals(0f, follower.jams.get().song().tracks()[1].gain())

        follower.publish(jam(LiveTrack("bass", listOf(synth("sub"))), LiveTrack("drums", listOf(Sample(0.0, 0.0, "kick")))))
        assertTrue(follower.engineSource.muted(0), "the bass, now the first lane, is still muted")
        assertEquals(0f, follower.jams.get().song().tracks()[0].gain())
        assertEquals(1f, follower.jams.get().song().tracks()[1].gain())
    }

    @Test
    fun aJamThatFailsLeavesTheOneBeforeItPlaying() {
        val follower = JamFollower()
        follower.publish(jam(LiveTrack("bass", listOf(synth("sub")))))
        val playing = follower.jams.get()

        assertThrows<IllegalArgumentException> { follower.publish(jam(LiveTrack("bass", listOf(synth("moog"))))) }
        assertSame(playing, follower.jams.get())
    }

    private fun jam(vararg tracks: LiveTrack) = LiveJam(120.0, 4.0, tracks.toList())

    private fun synth(name: String, note: Int = 48) = Synth(0.0, 1.0, name, TimeVarMidiNote(note))

    @Test
    fun aBarWhoseNoteRestsHasNoNote() {
        val compiled = JamBridge().compile(LiveJam(120.0, 4.0, listOf(
            LiveTrack("lead", listOf(Synth(1.0, 1.0, "lead", TimeVarMidiNote(listOf(60, null, 67))))))))

        assertEquals(12.0, compiled.lengthBeats)
        val notes = (compiled.jam().song().tracks()[0] as MelodyTrack).notes()
        assertEquals(listOf(1.0 to 60, 9.0 to 67), notes.map { it.beat() to (it.voice() as Voice.Pitch).midiNote() })
    }
}
