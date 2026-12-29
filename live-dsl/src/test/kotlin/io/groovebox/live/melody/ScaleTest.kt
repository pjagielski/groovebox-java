package io.groovebox.live.melody

import io.groovebox.live.melody.Intervals.major
import io.groovebox.live.melody.Intervals.minor
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.beats
import io.groovebox.live.pattern.computeForBar
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.synth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScaleTest {

    @Test
    fun aScalePhraseOfRestsEndsAtTheLoopBoundary() {
        val rests = cycle(0).mapIndexed { index, _ ->
            check(index <= 4) { "Read past the loop" }
            null
        }
        val steps = Scale(C, major).phrase(degrees(rests), cycle(1))
        assertEquals(0, steps.synth("lead").beats(4).size)
    }

    @Test
    fun timevarsEndWithTheShortestSequenceOfDegrees() {
        val bars = timevars(cycle(0), sequenceOf(2))
        val steps = Scale(C, major).phrase(bars, cycle(1)).toList()
        assertEquals(listOf(listOf(C, E)), steps.map { it.midinote.values })
    }

    @Test
    fun timevarsEndWithTheShortestSequenceOfChords() {
        val bars = timevars(sequenceOf(Chord.I), cycle(Chord.IV))
        assertEquals(listOf(TimeVarDegrees(listOf(Degrees(0, 2, 4), Degrees(3, 5, 7)))), bars.toList())
    }

    @Test
    fun aNullDurationEndsAScalePhraseToo() {
        val steps = Scale(C, major).phrase(degrees(cycle(0)), listOf(1, null, 2))
        assertEquals(listOf(0.0), steps.map { it.beat }.toList())
    }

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

    @Test
    fun aPhraseKeptInAValPlaysFromTheTopEachTimeItIsAdded() {
        val scale = Scale(C, major)
        val phrases = listOf(
            scale.phrase(degrees(listOf(0, 2, 4)), listOf(1.0, 1.0, 1.0)),
            scale.phrase(degrees(cycle(0, 2)), cycle(0.5, 1.0)),
            scale.phrase(timevars(cycle(0, 1), cycle(4, 5)), cycle(1.0)))
        for (phrase in phrases) {
            val first = phrase.synth("a").beats(3)
            assertEquals(0.0, first.first().beat)
            assertEquals(first, phrase.synth("a").beats(3))
        }
    }

    @Test
    fun aRestInOneBarOfTimevarsIsARestInThatBarAlone() {
        val rests = listOf(0, null, 1).asSequence()
        val steps = Scale(C, major).phrase(timevars(rests, listOf(2, 4, null).asSequence(), cycle(7)), listOf(1.0, 1.0, 1.0)).toList()

        assertEquals(listOf(listOf(60, 64, 72), listOf(null, 67, 72), listOf(62, null, 72)), steps.map { it.midinote.values })
        assertEquals(67, steps[1].midinote.first())
        assertEquals(listOf(null, 55, 60), steps[1].low().midinote.values)

        // a chord in one bar and none in the next: each of its voices rests there
        val chords = Scale(C, major).phrase(timevars(sequenceOf(Chord.I), sequenceOf(null)), listOf(4.0)).toList()
        assertEquals(listOf(listOf(60, null), listOf(64, null), listOf(67, null)), chords.map { it.midinote.values })
    }
}
