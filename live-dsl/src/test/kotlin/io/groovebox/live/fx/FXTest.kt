package io.groovebox.live.fx

import io.groovebox.live.param.Const
import io.groovebox.live.param.LFO
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.beats
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.fx
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FXTest {

    @Test
    fun shouldMergeFXParams() {
        val patterns = repeat(1.0).sample("test")
            .fx("test-fx", "a" to 1)
            .fx("test-fx", "b" to 2)
            .beats(2)

        val expected = FXMap("test-fx" to FX("test-fx", "a" to Value.Fixed(1), "b" to Value.Fixed(2)))
        assertEquals(listOf(expected, expected), patterns.map(Sample::fxs))
    }

    @Test
    fun shouldCreateValueList() {
        val patterns = repeat(1.0).sample("test")
            .fx("test-fx", "a" to cycle(1, 2, 3))
            .beats(4)

        assertEquals(
            listOf(1, 2, 3, 1).map { FXMap("test-fx" to FX("test-fx", "a" to Value.Fixed(it))) },
            patterns.map(Sample::fxs))
    }

    @Test
    fun theNamedEffectsCarryTheirParams() {
        val note = repeat(1.0).sample("test")
            .lpf(800).hpf(40).djf(0.4).squiz(2).waveDist(0.5).dist(1.2).chop(4)
            .beats(1).single()

        assertEquals(
            mapOf(
                "lpf" to setOf("cutoff", "res"), "hpf" to setOf("cutoff"), "djf" to setOf("cutoff"),
                "squiz" to setOf("ratio"), "waveDist" to setOf("shape"), "dist" to setOf("drive"),
                "chop" to setOf("chop")
            ),
            note.fxs.mapValues { it.value.params.keys })
    }

    @Test
    fun aChopTakesTheNextCountOfItsSequenceOnEachNote() {
        val notes = repeat(1.0).sample("test").chop(cycle(4, 2)).beats(3)

        assertEquals(
            listOf(4, 2, 4).map { Value.Fixed(it) },
            notes.map { it.fxs.getValue("chop").params.getValue("chop") })
    }

    @Test
    fun aComputedKrushIsAKrush() {
        // punkt filed a krush of computed params under "dist", where it would drive a distortion
        val note = repeat(1.0).sample("test")
            .krush(LFO(4, 8, 2), Const(0.5))
            .beats(1).single()

        assertEquals(setOf("krush"), note.fxs.keys)
        assertEquals(setOf("bits", "crush", "amp", "sus"), note.fxs.getValue("krush").params.keys)
    }
}
