package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Diagnostic.Severity.ERROR
import io.groovebox.live.host.Diagnostic.Severity.WARNING
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.Timings
import io.groovebox.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class ReadoutsTest {
    private fun at(beat: Double, length: Double = 8.0, perBar: Int = 4) =
        AudioEngine.Position(Song(120.0, perBar, emptyList()), beat, length, 120.0)

    @Test
    fun barAndBeatCountFromOne() {
        assertEquals("Bar 1 / 2 · Beat 1", Readouts.barAndBeat(at(0.0)))
        assertEquals("Bar 1 / 2 · Beat 4", Readouts.barAndBeat(at(3.99)))
        assertEquals("Bar 2 / 2 · Beat 3", Readouts.barAndBeat(at(6.5)))
        assertEquals("Bar 3 / 3 · Beat 2", Readouts.barAndBeat(at(7.0, length = 9.0, perBar = 3)))
    }

    @Test
    fun nothingPlayingIsDashes() {
        assertEquals("Bar – · Beat –", Readouts.barAndBeat(null))
    }

    @Test
    fun bpmHasAFractionOnlyWhenItHasOne() {
        assertEquals("120 BPM", Readouts.bpm(120.0))
        assertEquals("92.5 BPM", Readouts.bpm(92.5).replace(',', '.'))
    }

    @Test
    fun aSuccessSaysWhenItIsHeardAndHowLongItTook() {
        val success = Evaluation.Success(LiveJam.silent(), Timings(212.milliseconds, 3.milliseconds),
            listOf(Diagnostic(WARNING, "unused")))
        assertEquals("Playing from the next loop · compiled in 212 ms, ran in 3 ms · 1 warning", Readouts.status(success))
        assertEquals("Playing now · compiled in 212 ms, ran in 3 ms · 1 warning", Readouts.status(success, takenNow = true))
    }

    @Test
    fun aFailureCountsItsErrorsAndTellsTheFirst() {
        val failure = Evaluation.Failure(listOf(
            Diagnostic(WARNING, "unused", 1, 1),
            Diagnostic(ERROR, "unresolved reference: kik", 4, 9),
            Diagnostic(ERROR, "expected }"),
        ), Timings(180.milliseconds, 0.milliseconds))
        assertEquals("2 errors: 4:9: unresolved reference: kik · compiled in 180 ms, ran in 0 ms · the old jam plays on",
            Readouts.status(failure))
        assertEquals("1 error: boom · the old jam plays on",
            Readouts.status(Evaluation.Failure(listOf(Diagnostic(ERROR, "boom")), null)))
    }

    @Test
    fun theFakeClockMovesThePlayheadAtTheJamsTempo() {
        val engine = FakeLiveEngine()
        engine.publish(LiveJam(120.0, 8.0, emptyList()))
        val clock = FakeEngineClock(engine)
        clock.tick(0)
        engine.play()
        clock.tick(500_000_000)
        assertEquals(1.0, engine.position()!!.beat(), 1e-9)
        engine.stop()
        clock.tick(10_000_000_000)
        engine.play()
        clock.tick(10_250_000_000)
        // stopped for nine and a half seconds, and play starts again from the first beat
        assertEquals(0.5, engine.position()!!.beat(), 1e-9)
    }
}
