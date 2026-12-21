package io.groovebox.live.param

import io.groovebox.live.melody.C
import io.groovebox.live.melody.Intervals
import io.groovebox.live.melody.Scale
import io.groovebox.live.melody.degrees
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.beats
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.param
import io.groovebox.live.pattern.params
import io.groovebox.live.pattern.synth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ParamsTest {

    @Test
    fun shouldMergeParams() {
        val lfo = LFO(1, 2, 4)
        val patterns = Scale(C, Intervals.major)
            .phrase(degrees(cycle(0, 1, 2)), cycle(1.0))
            .synth("test")
            .params("a" to 1, "b" to 2)
            .params("c" to lfo)
            .beats(2)

        val expected = ParamMap("a" to Value.Fixed(1), "b" to Value.Fixed(2), "c" to Value.Dynamic(lfo))
        assertEquals(listOf(expected, expected), patterns.map(Synth::params))
    }

    @Test
    fun aParamTakesTheNextValueOfItsSequenceOnEachNote() {
        val patterns = Scale(C, Intervals.major)
            .phrase(degrees(cycle(0)), cycle(1.0))
            .synth("test")
            .param("cutoff" to cycle(500, 1000))
            .beats(3)

        assertEquals(
            listOf(listOf("cutoff" to 500f), listOf("cutoff" to 1000f), listOf("cutoff" to 500f)),
            patterns.map { it.params.compute(0.0) })
    }

    @Test
    fun aComputedParamIsComputedAtTheBeatItIsAskedFor() {
        val params = ParamMap("cutoff" to Value.Dynamic(LFO(100.0, 1100.0)), "res" to Value.Fixed(0.2))

        assertEquals(listOf("cutoff" to 1100f, "res" to 0.2f), params.compute(1.0))
    }
}
