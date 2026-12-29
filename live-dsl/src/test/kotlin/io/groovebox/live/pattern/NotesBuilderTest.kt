package io.groovebox.live.pattern

import io.groovebox.live.melody.C
import io.groovebox.live.melody.Chord
import io.groovebox.live.melody.Intervals.minor
import io.groovebox.live.melody.Scale
import io.groovebox.live.melody.chords
import io.groovebox.live.melody.degrees
import io.groovebox.live.melody.sharp
import io.groovebox.live.melody.timevars
import io.groovebox.live.melody.toDegrees
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotesBuilderTest {

    @Test
    fun notesWrittenOutOfOrderAreCutToTheFinalLoopLength() {
        val notes = patterns(1) {
            +listOf(Sample(5.0, 1.0, "a"), Sample(1.0, 1.0, "b"), Sample(0.0, 1.0, "c"))
            beats = 4
        }
        assertEquals(listOf(0.0, 1.0), notes.map { it.beat })
    }

    private fun List<Note>.inBar(bar: Int) = map { Triple(it.beat, it.duration, it.computeForBar(bar)) }

    private fun assertContainsAll(expected: List<Triple<Double, Double, Int?>>, actual: List<Triple<Double, Double, Int?>>) =
        assertTrue(actual.containsAll(expected)) { "$actual does not contain all of $expected" }

    @Test
    fun shouldCreateNotePattern() {
        val scale = Scale(C.sharp(), minor)
        val notes = patterns(beats = 8) {
            + scale
                .phrase(
                    degrees(listOf(0, 0, 0, -4, -4, -4, -2, -2, -2, -1, -1, -1)),
                    cycle(0.75, 0.75, 0.5)
                )
                .synth("shape")

            val ch1 = listOf(7, 4)
            val ch2 = listOf(9, 4)
            val ch3 = listOf(7, 5)
            val ch4 = listOf(9, 5)
            val ch5 = listOf(8, 3)
            val ch6 = listOf(7, 3)
            val ch7 = listOf(6, 3)

            + scale.phrase(
                chords(listOf(ch1, ch2, ch1, ch3, ch4, ch3, ch3, ch4, ch3, ch5, ch6, ch7)),
                cycle(0.75, 0.75, 0.5)
            ).synth("shape")
        }

        assertEquals(
            listOf(
                Triple(0.0, 0.75, 61), Triple(0.0, 0.75, 68), Triple(0.0, 0.75, 73),
                Triple(0.75, 0.75, 61), Triple(0.75, 0.75, 68), Triple(0.75, 0.75, 76),
                Triple(1.5, 0.5, 61), Triple(1.5, 0.5, 68), Triple(1.5, 0.5, 73),
                Triple(2.0, 0.75, 54), Triple(2.0, 0.75, 69), Triple(2.0, 0.75, 73),
                Triple(2.75, 0.75, 54), Triple(2.75, 0.75, 69), Triple(2.75, 0.75, 76),
                Triple(3.5, 0.5, 54), Triple(3.5, 0.5, 69), Triple(3.5, 0.5, 73),
                Triple(4.0, 0.75, 57), Triple(4.0, 0.75, 69), Triple(4.0, 0.75, 73),
                Triple(4.75, 0.75, 57), Triple(4.75, 0.75, 69), Triple(4.75, 0.75, 76),
                Triple(5.5, 0.5, 57), Triple(5.5, 0.5, 69), Triple(5.5, 0.5, 73),
                Triple(6.0, 0.75, 59), Triple(6.0, 0.75, 66), Triple(6.0, 0.75, 75),
                Triple(6.75, 0.75, 59), Triple(6.75, 0.75, 66), Triple(6.75, 0.75, 73),
                Triple(7.5, 0.5, 59), Triple(7.5, 0.5, 66), Triple(7.5, 0.5, 71)
            ),
            notes.inBar(0))
    }

    @Test
    fun shouldCreateNoteList() {
        val scale = Scale(C.sharp(), minor)
        val notes = patterns(beats = 8) {
            + scale
                .phrase(
                    degrees(listOf(0, 0, 0)),
                    listOf(0.75, 0.75, 0.5)
                )
                .synth("shape")
        }

        assertEquals(
            listOf(Triple(0.0, 0.75, 61), Triple(0.75, 0.75, 61), Triple(1.5, 0.5, 61)),
            notes.inBar(0))
    }

    @Test
    fun shouldTerminateChordSequence() {
        val progression = listOf(Chord.I, Chord.IV, Chord.VI, Chord.VII)
        val scale = Scale(C.sharp(), minor)
        val notes = patterns(beats = 8) {
            + scale
                .phrase(
                    chords(cycle(progression)),
                    listOf(1.0)
                )
                .synth("shape")
        }

        assertEquals(
            listOf(Triple(0.0, 1.0, 61), Triple(0.0, 1.0, 64), Triple(0.0, 1.0, 68)),
            notes.inBar(0))
    }

    @Test
    fun shouldCreateRestsForNull() {
        val progression = listOf(Chord.I, Chord.IV)
        val scale = Scale(C.sharp(), minor)
        val notes = patterns(beats = 4) {
            + scale
                .phrase(progression.flatMap { listOf(null, it, null) }.toDegrees(), cycle(1.0, 0.75, 0.25))
                .synth("test")
        }

        assertEquals(
            listOf(
                Triple(1.0, 0.75, 61), Triple(1.0, 0.75, 64), Triple(1.0, 0.75, 68),
                Triple(3.0, 0.75, 66), Triple(3.0, 0.75, 69), Triple(3.0, 0.75, 73)
            ),
            notes.inBar(0))
    }

    @Test
    fun shouldCreateTimeVarChords() {
        val scale = Scale(C.sharp(), minor)
        val notes = patterns(beats = 4) {
            + scale
                .phrase(
                    timevars(cycle(Chord.I), cycle(Chord.IV, Chord.IV, Chord.V)),
                    cycle(1.0)
                )
                .synth("test")
        }

        assertContainsAll(
            listOf(
                Triple(0.0, 1.0, 61), Triple(0.0, 1.0, 64), Triple(0.0, 1.0, 68),
                Triple(1.0, 1.0, 61), Triple(1.0, 1.0, 64), Triple(1.0, 1.0, 68)
            ),
            notes.inBar(0))
        assertContainsAll(
            listOf(
                Triple(0.0, 1.0, 66), Triple(0.0, 1.0, 69), Triple(0.0, 1.0, 73),
                Triple(1.0, 1.0, 66), Triple(1.0, 1.0, 69), Triple(1.0, 1.0, 73),
                Triple(2.0, 1.0, 68), Triple(2.0, 1.0, 71), Triple(2.0, 1.0, 75)
            ),
            notes.inBar(1))
    }

    @Test
    fun shouldCreateTimeVarArp() {
        val scale = Scale(C.sharp(), minor)
        val notes = patterns(beats = 4) {
            val arp1 = cycle(arp((0..3).toList(), 4)).flatMap { listOf(it, null) }
            val arp2 = cycle(arp((2..5).toList(), 4)).flatMap { listOf(it, null) }

            + scale
                .phrase(
                    timevars(arp1, arp2),
                    cycle(0.5)
                )
                .synth("test")
        }

        assertContainsAll(
            listOf(Triple(0.0, 0.5, 61), Triple(1.0, 0.5, 63), Triple(2.0, 0.5, 64), Triple(3.0, 0.5, 66)),
            notes.inBar(0))
        assertContainsAll(
            listOf(Triple(0.0, 0.5, 64), Triple(1.0, 0.5, 66), Triple(2.0, 0.5, 68), Triple(3.0, 0.5, 69)),
            notes.inBar(1))
    }
}
