package io.groovebox.live.param

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LFOTest {

    private fun assertAt(lfo: LFO, vararg expected: Pair<Double, Double>) =
        expected.forEach { (beat, value) -> assertEquals(value, lfo.compute(beat).toDouble(), 0.1, "at beat $beat") }

    @Test
    fun lfoTest() {
        assertAt(LFO(100.0, 1100.0),
            0.0 to 600.0, 1.0 to 1100.0, 2.0 to 600.0, 3.0 to 100.0,
            4.0 to 600.0, 5.0 to 1100.0, 6.0 to 600.0, 7.0 to 100.0)
    }

    @Test
    fun lfoLengthTest() {
        assertAt(LFO(100.0, 1100.0, length = 2.0),
            0.0 to 600.0, 2.0 to 1100.0, 4.0 to 600.0, 6.0 to 100.0, 8.0 to 600.0, 10.0 to 1100.0)
    }

    @Test
    fun lfoStartTest() {
        assertAt(LFO(100.0, 1100.0, length = 2.0, startBeat = 2.0),
            0.0 to 100.0, 2.0 to 600.0, 4.0 to 1100.0, 6.0 to 600.0,
            8.0 to 100.0, 10.0 to 600.0, 12.0 to 1100.0)
    }

    @Test
    fun anLfoOfWholeNumbersTakesThemAsDoubles() {
        assertEquals(LFO(1000.0, 3200.0, 1.5, 0.0), LFO(1000, 3200, length = 1.5))
    }

    @Test
    fun anLfoOfNoLengthIsRefusedWhereItIsWritten() {
        assertThrows<IllegalArgumentException> { LFO(200, 2000, 0) }
    }
}
