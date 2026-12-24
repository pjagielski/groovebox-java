package io.groovebox.live.engine

import io.groovebox.audio.Fill
import io.groovebox.audio.OfflineEngine
import io.groovebox.live.LiveJam
import io.groovebox.live.MasterBuilder
import io.groovebox.live.jam
import io.groovebox.live.param.Computable
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/** The script's `master { }` from the block to the engine. */
class MasterTest {
    @Test
    fun eachEffectStandsWhereTheScriptPutsItAndTheOthersAreOff() {
        assertEquals(MasterSettings(), at { })
        assertEquals(MasterSettings(filter = 0.2), at { djf(0.2) })
        assertEquals(MasterSettings(dub = 0.3), at { dub(0.3) })
        assertEquals(MasterSettings(crush = 0.4), at { crush(0.4) })
        assertEquals(MasterSettings(dirty = 0.5), at { dirty(0.5) })
        assertEquals(MasterSettings(talkbox = 0.6), at { talkbox(0.6) })
        assertEquals(MasterSettings(scatter = 0.7), at { scatter(0.7) })
        assertEquals(MasterSettings(filter = 1.0, crush = 1.0), at { djf(3); crush(3) }, "no further than the pad goes")
    }

    @Test
    fun nothingOfAnEffectIsNoneOfItButForTheTalkboxWhichSingsA() {
        assertEquals(MasterSettings(talkbox = 0.0), at { djf(0.5); dub(0); crush(0); dirty(0.0); talkbox(0); scatter(0) })
    }

    @Test
    fun theRepeatsAreFillsOfTheScriptsLoopAndTheLastBeatsOfItUnlessToldWhere() {
        assertEquals(listOf(Fill(Fill.Kind.STUTTER, 4.0, 7.0, 1.0, 8.0), Fill(Fill.Kind.BEAT_REPEAT, 0.5, 2.0, 4.0, 8.0)),
            fills { stutter(4); beatRepeat(times = 0.5, at = 2, length = 4) })
        assertEquals(listOf(Fill(Fill.Kind.STUTTER, 1.0, 6.0, 2.0, 8.0)), fills { stutter(0.5, length = 2) }, "a beat at most is kept")
        assertEquals(emptyList<Fill>(), fills { stutter(4, at = 8); beatRepeat(4, length = 0) }, "beats that never come")
    }

    @Test
    fun aKnobTurnsAFillInTheLoopUnderWay() {
        val follower = JamFollower()
        follower.publish(made { stutter(times = 4, at = 3) })
        val before = follower.jams.get().fills()
        follower.turn { KnobTurn("master", Knob.Master("stutter", "times"), 4, 8).on(it) }
        assertSame(before, follower.jams.get().fills())
        assertEquals(8.0, before.now().single().times())
    }

    @Test
    fun theEffectsAreToldWithTheJamThatIsHeardAndMovedOnesAsItGoes() {
        val told = mutableListOf<MasterSettings>()
        val follower = JamFollower(master = told::add)
        follower.publish(made { crush(0.2) })
        val engine = OfflineEngine(follower)
        engine.render(4.0, 120.0)
        assertEquals(listOf(0.2), told.map { it.crush }, "once, as it stays")
        follower.publish(made { crush(Computable { beat -> beat / 100 }) })
        engine.render(3.0, 120.0)
        assertEquals(1, told.size, "not before its loop")
        engine.render(5.0, 120.0)
        val moved = told.drop(1).map { it.crush }
        assertEquals(moved.sorted().distinct(), moved)
        assertEquals(true, moved.size > 40, "more often than every sixteenth: ${moved.size}")
        assertEquals(0.12, moved.last(), 0.005, "by the beat since Play, not the loop's")
    }

    @Test
    fun aKnobOverTheMixTurnsNoTracksEffectOfTheSameName() {
        val before = jam(beats = 4) {
            track("drums") { djf(cutoff = 0.3); + repeat(1).sample(kick) }
            master { djf(0.3) }
        }
        val after = KnobTurn("master", KnobTurn.FILTER, 0.3, 0.6).on(before)
        assertEquals(before.tracks, after.tracks)
        assertEquals(made { djf(0.6) }.master, after.master)
    }

    @Test
    fun theFilterFirstTurnedByHandIsPutIntoAJamThatHadNone() {
        assertEquals(made { djf(0.2) }, KnobTurn("master", KnobTurn.FILTER, 0.5, 0.2).on(made { }))
        val swept = made { djf(Computable { 0.5 }) }
        assertEquals(swept, KnobTurn("master", KnobTurn.FILTER, 0.5, 0.2).on(swept))
        assertEquals(made { }, KnobTurn("master", Knob.Master("crush", "amount"), 0.5, 0.2).on(made { }))
    }

    @Test
    fun anEffectThatCannotBeWorkedOutFailsTheScriptAndTheOldJamStays() {
        val follower = JamFollower()
        follower.publish(made { crush(0.2) })
        assertThrows(IllegalStateException::class.java) { follower.publish(made { dub(Computable { error("no") }) }) }
        assertThrows(IllegalArgumentException::class.java) { follower.publish(made { dub(Double.NaN) }) }
        assertEquals(0.2, follower.masterAtStart().crush)
    }

    private fun at(body: MasterBuilder.() -> Unit) = MasterPart(made(8, body)).at(0.0)

    private fun fills(body: MasterBuilder.() -> Unit) = MasterPart(made(8, body)).fills.now()

    private fun made(beats: Number = 4, body: MasterBuilder.() -> Unit): LiveJam = jam(beats = beats) {
        track("drums") { + repeat(1).sample(kick) }
        master(body)
    }
}
