package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Diagnostic.Severity.ERROR
import io.groovebox.live.host.Diagnostic.Severity.WARNING
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.Timings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class ReadoutsTest {
    @Test
    fun barAndBeatCountFromOne() {
        val jam = LiveJam(120.0, 8.0, emptyList())
        assertEquals("1.1", Readouts.barAndBeat(jam, 0.0))
        assertEquals("1.4", Readouts.barAndBeat(jam, 3.99))
        assertEquals("2.3", Readouts.barAndBeat(jam, 6.5))
        assertEquals("3.2", Readouts.barAndBeat(LiveJam(120.0, 9.0, emptyList(), beatsPerBar = 3), 7.0))
        // the engine's loop is several of a short jam's, and the bars are the jam's own
        assertEquals("1.2", Readouts.barAndBeat(jam, 17.0))
    }

    @Test
    fun nothingPlayingIsDashes() {
        assertEquals("–.–", Readouts.barAndBeat(LiveJam.silent(), -1.0))
        assertEquals("", Readouts.load(null))
    }

    @Test
    fun bpmHasAFractionOnlyWhenItHasOne() {
        assertEquals("120", Readouts.bpm(120.0))
        assertEquals("92.5", Readouts.bpm(92.5))
    }

    @Test
    fun theLoadIsTheRenderAndTheQueue() {
        assertEquals("Render 1.9 of 11.6 ms, queue 71 of 93 ms",
            Readouts.load(AudioEngine.AudioDiagnostics(4096, 92.9, 71.2, 1.94)))
        assertEquals("Render – of 11.6 ms, queue 0 of 93 ms",
            Readouts.load(AudioEngine.AudioDiagnostics(4096, 92.9, 0.0, Double.NaN)))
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
