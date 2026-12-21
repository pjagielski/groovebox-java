package io.groovebox.live.melody

import io.groovebox.live.melody.Intervals.major
import io.groovebox.live.melody.Intervals.minor
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.computeForBar
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.synth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScaleTest {

    @Test
    fun shouldComputeMajorScale() {
        val scale = Scale(C, major)

        assertEquals(C, scale.note(0))
        assertEquals(D, scale.note(1))
        assertEquals(E, scale.note(2))
        assertEquals(F, scale.note(3))
        assertEquals(B.low(), scale.note(-1))
        assertEquals(A.low(), scale.note(-2))
        assertEquals(G.low(), scale.note(-3))
    }

    @Test
    fun shouldComputeMinorScale() {
        val scale = Scale(C.sharp(), minor)

        assertEquals(C.sharp(), scale.note(0))
        assertEquals(D.sharp(), scale.note(1))
        assertEquals(E, scale.note(2))
        assertEquals(F.sharp(), scale.note(3))
        assertEquals(B - 12, scale.note(-1))
        assertEquals(A - 12, scale.note(-2))
        assertEquals(G.sharp() - 12, scale.note(-3))
        assertEquals(F.sharp() - 12, scale.note(-4))
        assertEquals(E - 12, scale.note(-5))
    }

    @Test
    fun shouldCreateDegreePhrase() {
        val phrase = Scale(C, major)
            .phrase(degrees(listOf(0, 2, 4, 2, 0)), cycle(0.5, 1.0))
            .synth("test")
            .toList()

        assertEquals(
            listOf(
                Triple(0.0, 0.5, 60),
                Triple(0.5, 1.0, 64),
                Triple(1.5, 0.5, 67),
                Triple(2.0, 1.0, 64),
                Triple(3.0, 0.5, 60)
            ),
            phrase.map { Triple(it.beat, it.duration, (it as Note).computeForBar(0)) })
    }
}
