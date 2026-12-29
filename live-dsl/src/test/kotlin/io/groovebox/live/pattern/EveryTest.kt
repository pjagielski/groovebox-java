package io.groovebox.live.pattern

import io.groovebox.live.melody.C
import io.groovebox.live.melody.Intervals.major
import io.groovebox.live.melody.Scale
import io.groovebox.live.melody.degrees
import io.groovebox.live.melody.low
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EveryTest {

    val scale = Scale(C, major)

    @Test
    fun aStepMovedIntoTheLoopStillSounds() {
        val notes = scale.phrase(degrees(repeat(0)), repeat(1.0), at = 1.0)
            .all({ it.copy(beat = it.beat - 1) }).synth("lead").beats(2)
        assertEquals(listOf(0.0, 1.0), notes.map { it.beat })
    }

    @Test
    fun restsAtTheEndOfAnEndlessPhraseStillReachTheEndOfTheLoop() {
        val durations = repeat(1).onEachIndexed { index, _ -> check(index <= 8) { "Read past the loop" } }
        val steps = durations.phrase()
        val notes = steps.all(Step::rest, from = 2).sample(kick).beats(8)
        assertEquals(listOf(0.0, 1.0), notes.map { it.beat })
        assertEquals(emptyList<Sample>(), steps.every(1, Step::rest).sample(kick).beats(8))
    }

    @Test
    fun shouldProcessNoteWithEvery() {
        val phrase = scale.phrase(
            degrees(repeat(0)), repeat(1.0)
        ).take(8).every(4, Step::low)

        assertEquals(listOf(C.low(), C, C, C, C.low(), C, C, C), phrase.map { it.midinote.compute(0) }.toList())
    }

    @Test
    fun shouldProcessNoteWithEveryStartingFromGivenIndex() {
        val phrase = scale.phrase(
            degrees(repeat(0)), repeat(1.0)
        ).take(8).every(4, Step::low, from = 2)

        assertEquals(listOf(C, C, C.low(), C, C, C, C.low(), C), phrase.map { it.midinote.compute(0) }.toList())
    }

    @Test
    fun shouldAddRests() {
        val phrase = scale.phrase(
            degrees(repeat(0)), repeat(1.0)
        ).take(8).every(3, Step::rest, from = 3)

        assertEquals(listOf(0.0, 1.0, 2.0, 4.0, 5.0, 7.0), phrase.map(Step::beat).toList())
    }

    @Test
    fun shouldAddRestsToAll() {
        val phrase = scale.phrase(
            degrees(repeat(0)), repeat(1.0)
        ).take(8).all(Step::rest, from = 3)

        assertEquals(listOf(0.0, 1.0, 2.0), phrase.map(Step::beat).toList())
    }

    @Test
    fun shouldAddRestsToAllWithinRange() {
        val phrase = scale.phrase(
            degrees(repeat(0)), repeat(1.0)
        ).take(8).all(Step::rest, (4..6))

        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 7.0), phrase.map(Step::beat).toList())
    }

    @Test
    fun shouldAddRestsEveryBeatWithinRange() {
        val phrase = scale.phrase(
            degrees(repeat(0)), repeat(0.25)
        ).take(8).every(4, Step::rest, (0..1))

        assertEquals(listOf(0.5, 0.75, 1.5, 1.75), phrase.map(Step::beat).toList())
    }
}
