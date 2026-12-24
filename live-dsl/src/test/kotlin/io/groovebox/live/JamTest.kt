package io.groovebox.live

import io.groovebox.live.fx.FX
import io.groovebox.live.fx.FXMap
import io.groovebox.live.melody.C
import io.groovebox.live.melody.Intervals.minor
import io.groovebox.live.melody.Scale
import io.groovebox.live.melody.degrees
import io.groovebox.live.param.LFO
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import io.groovebox.live.pattern.synth
import io.groovebox.live.pattern.track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JamTest {

    private val scale = Scale(C, minor)

    @Test
    fun aJamIsTheLoopItsPatternsMake() {
        val jam = jam(bpm = 100, beats = 4, beatsPerBar = 3) {
            + repeat(1).sample(kick)
        }

        assertEquals(LiveJam(100.0, 4.0, listOf(jam.tracks.single()), 3), jam)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), jam.tracks.single().notes.map(Note::beat))
    }

    @Test
    fun theTopsPatternsGoToTheTrackOfTheirSound() {
        val jam = jam(beats = 4) {
            + repeat(1).sample(kick)
            + scale.phrase(degrees(cycle(0)), cycle(2.0)).synth("tr808")
            + repeat(2).sample("claps", at = 1.0)
            + scale.phrase(degrees(cycle(4)), cycle(1.0)).synth("tb303")
        }

        assertEquals(listOf("drums", "tr808", "tb303"), jam.tracks.map(LiveTrack::name))
        assertEquals(
            listOf("kick", "kick", "claps", "kick", "kick", "claps"),
            jam.tracks[0].notes.map { (it as Sample).name })
    }

    @Test
    fun aNoteOnANumberedTrackGoesToThatTrack() {
        val jam = jam(beats = 4) {
            track(1).delay(level = 0.75, echo = 0.5, echotime = 4.0)
            + scale.phrase(degrees(cycle(0)), cycle(1.0)).synth("lead").track(1)
            + scale.phrase(degrees(cycle(2)), cycle(1.0)).synth("bass").track(1)
        }

        val track = jam.tracks.single()
        assertEquals("1", track.name)
        assertEquals(setOf("lead", "bass"), track.notes.map { (it as io.groovebox.live.pattern.Synth).name }.toSet())
        assertEquals(Value.Fixed(4.0), track.fxs.getValue("delay").params["echotime"])
    }

    @Test
    fun aNamedTrackHasItsLevelMuteAndEffects() {
        val lfo = LFO(0.3, 0.4, 8)
        val jam = jam(beats = 8) {
            track("bass") {
                gain = 0.5
                mute()
                reverb(level = 0.5, drywet = 0.3, damp = 0.1)
                djf(lfo)
                djf(lfo, LFO(0.8, 0.9, 4))
                + scale.low().phrase(degrees(cycle(0, -4)), cycle(2.0)).synth("tr808")
            }
        }

        val bass = jam.tracks.single()
        assertEquals(0.5f, bass.gain)
        assertTrue(bass.muted)
        assertEquals(4, bass.notes.size)
        assertEquals(setOf("reverb", "djf"), bass.fxs.keys)
        assertEquals(FX("djf", "cutoff" to Value.Dynamic(lfo), "res" to Value.Dynamic(LFO(0.8, 0.9, 4))), bass.fxs["djf"])
    }

    @Test
    fun theTracksDeclaredComeFirstAndKeepWhatTheTopAddsToThem() {
        val jam = jam(beats = 2) {
            + repeat(1).sample("hat")
            track("drums") { gain = 0.8 }
            track("pad")
        }

        assertEquals(listOf("drums", "pad"), jam.tracks.map(LiveTrack::name))
        assertEquals(0.8f, jam.tracks[0].gain)
        assertEquals(2, jam.tracks[0].notes.size)
        assertEquals(emptyList<Note>(), jam.tracks[1].notes)
    }

    @Test
    fun theMasterHasTheEffectsOverTheWholeMixAndASecondBlockAddsToIt() {
        val sweep = LFO(0.2, 0.5, 8)
        val jam = jam(beats = 16) {
            master { djf(sweep); stutter(times = 4, at = 15) }
            master { dub(0.3) }
        }
        assertEquals(FXMap(
            "djf" to FX("djf", "cutoff" to Value.Dynamic(sweep)),
            "stutter" to FX("stutter", "times" to Value.Fixed(4), "length" to Value.Fixed(1), "at" to Value.Fixed(15)),
            "dub" to FX("dub", "amount" to Value.Fixed(0.3)),
        ), jam.master)
        assertTrue(jam(beats = 16) { }.master.isEmpty())
    }

    @Test
    fun aTrackIsNotCalledMasterBesideTheMaster() {
        assertEquals("master", jam { track("master") }.tracks.single().name)
        assertThrows(IllegalArgumentException::class.java) { jam { track("master"); master { dub(0.3) } } }
    }
}
