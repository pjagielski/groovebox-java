package io.groovebox.bench

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.model.PatternCompiler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Compile the published song offline, just as the live renderer will at the next loop. */
class BenchEngineTest {
    @Test
    fun samplesAndSynthsRepeatThroughoutDemoJam() {
        val engine = BenchEngine()
        val drums = LiveTrack("drums", listOf(Sample(0.0, 0.25, "bd")))
        val bass = LiveTrack("bass", listOf(Synth(1.5, 0.5, "tr808", TimeVarMidiNote(48))))
        engine.publish(LiveJam(120.0, 8.0, listOf(drums, bass)))

        val (samples, notes) = PatternCompiler.compileByTrack(engine.jam.song()).takeLast(2)
        assertEquals(listOf(0.0, 8.0, 16.0, 24.0), samples.map { it.beat() })
        assertEquals(listOf(1.5, 9.5, 17.5, 25.5), notes.map { it.beat() })
    }

    @Test
    fun aPartialRepeatStopsAtTheEndOfDemoJam() {
        val engine = BenchEngine()
        val drums = LiveTrack("drums", listOf(Sample(0.0, 0.25, "bd"), Sample(8.0, 0.25, "hat")))
        engine.publish(LiveJam(120.0, 12.0, listOf(drums)))
        val samples = PatternCompiler.compileByTrack(engine.jam.song()).last()
        assertEquals(listOf(0.0, 8.0, 12.0, 20.0, 24.0), samples.map { it.beat() })
    }
}
