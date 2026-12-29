package io.groovebox.live.pattern

import io.groovebox.live.melody.Chord
import io.groovebox.live.melody.E
import io.groovebox.live.melody.Intervals.minor
import io.groovebox.live.melody.Scale
import io.groovebox.live.melody.degrees
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ArpTest {

    @Test
    fun aTurningArpVisitsBothEndsOnceBeforeRetracingItsSteps() {
        assertEquals(listOf(0, 1, 2, 3, 4, 3, 2, 1, 0), arp(listOf(0, 1, 2, 3, 4), 9, ArpType.UPDOWN))
        assertEquals(listOf(0, 1, 2, 3, 2, 1, 0, 1), arp(listOf(0, 1, 2, 3), 8, ArpType.UPDOWN))
        assertEquals(listOf(3, 2, 1, 0, 1, 2, 3, 2), arp(listOf(0, 1, 2, 3), 8, ArpType.DOWNUP))
    }

    @Test
    @Suppress("DEPRECATION")
    fun shouldCreateUpArp() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 4, 5, 0, 1), arp(0, 5, 14, ArpType.UP))
    }

    @Test
    @Suppress("DEPRECATION")
    fun shouldCreateUpDownArp() {
        assertEquals(listOf(0, 1, 2, 1, 0, 1, 2, 1, 0, 1, 2, 1, 0, 1), arp(0, 5, 14, ArpType.UPDOWN))
    }

    @Test
    fun shouldCreateDownChordArp() {
        assertEquals(listOf(0, 4, 2, 0, 4, 2, 0, 4, 2), arp(Chord.I, 9, ArpType.DOWN))
    }

    @Test
    fun shouldCreateUpDownChordArp() {
        assertEquals(listOf(0, 2, 4, 2, 0, 2, 4, 2, 0), arp(Chord.I, 9, ArpType.UPDOWN))
    }

    @Test
    fun aTurningArpOverOneDegreeRepeatsIt() {
        assertEquals(listOf(5, 5, 5), arp(listOf(5), 3, ArpType.UPDOWN))
        assertEquals(listOf(5, 5, 5, 5), arp(listOf(5), 4, ArpType.DOWNUP))
    }

    @Test
    fun shouldUseArpWithChordProgression() {
        val scale = Scale(E, minor)
        val progression = listOf(Chord.I, Chord.IV, Chord.VI, Chord.VII)

        val pats = patterns(beats = 8) {
            + scale
                .phrase(degrees(progression.flatMap { arp(it, 6) }), repeat(0.25))
                .synth("test")
        }

        assertEquals(
            listOf(64, 67, 71, 64, 67, 71, 69, 72, 76, 69, 72, 76, 72, 76, 79, 72, 76, 79, 74, 78, 81, 74, 78, 81),
            pats.map { it.computeForBar(0) })
    }

    @Test
    fun shouldCreateArpWithOctaveLowEveryNthBeat() {
        val result = cycle(arp(listOf(1, 2, 3), 4))
            .every(5, { it - 7 })
            .take(12)
            .toList()

        assertEquals(listOf(-6, 2, 3, 1, 1, -5, 3, 1, 1, 2, -4, 1), result)
    }
}
