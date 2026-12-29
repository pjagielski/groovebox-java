package io.groovebox.live.pattern

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PatternTest {

    @Test
    fun aNullDurationEndsThePhrase() {
        val steps = sequenceOf(1, null, 2).phrase()
        assertEquals(listOf(Step(0.0, 1.0)), steps.toList())
    }

    @Test
    fun shouldCreatePhrase() {
        val phrase = repeat(1).phrase().take(8)

        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0), phrase.map(Step::beat).toList())
    }

    @Test
    fun shouldCreateSamplePhrase() {
        val phrase = repeat(1).phrase().sample("test").take(8)

        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0), phrase.map(Note::beat).toList())
    }

    @Test
    fun shouldCreatePattern() {
        val p1 = repeat(1.0).sample("bd_haus").beats(4)
        val p2 = cycle(1.0, 0.5).sample("bd_haus").beats(4)
        val p3 = cycle(0.75, 1.25).sample("bd_haus").beats(8)
        val p4 = cycle(2).sample("claps", at = 1.0).beats(4)

        assertEquals(listOf(0.0 to 1.0, 1.0 to 1.0, 2.0 to 1.0, 3.0 to 1.0), p1.map { it.beat to it.duration })
        assertEquals(listOf(0.0 to 1.0, 1.0 to 0.5, 1.5 to 1.0, 2.5 to 0.5, 3.0 to 1.0), p2.map { it.beat to it.duration })
        assertEquals(
            listOf(0.0 to 0.75, 0.75 to 1.25, 2.0 to 0.75, 2.75 to 1.25, 4.0 to 0.75, 4.75 to 1.25, 6.0 to 0.75, 6.75 to 1.25),
            p3.map { it.beat to it.duration })
        assertEquals(listOf(1.0 to 2.0, 3.0 to 2.0), p4.map { it.beat to it.duration })
    }

    @Test
    fun shouldCreateUsingRepeat() {
        val pats = patterns(beats = 4) {
            + repeat(1.0).sample("bd_haus")
        }

        assertEquals(listOf(0.0 to 1.0, 1.0 to 1.0, 2.0 to 1.0, 3.0 to 1.0), pats.map { it.beat to it.duration })
    }

    @Test
    fun shouldCreateUsingCycle() {
        val pats = patterns(beats = 4) {
            + cycle(0.75, 1.25).sample("bd_haus")
        }

        assertEquals(listOf(0.0 to 0.75, 0.75 to 1.25, 2.0 to 0.75, 2.75 to 1.25), pats.map { it.beat to it.duration })
    }

    @Test
    fun shouldCreateCycle() {
        assertEquals(listOf(1, 2, 1, 2, 1, 2), cycle(1..2).take(6).toList())
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 0, 1, 2, 3), cycle(cycle((0..3)).take(6).toList()).take(10).toList())
    }

    @Test
    fun shouldCreateCycleWithNulls() {
        assertEquals(listOf(1, null, 1, null, 1, null), cycle(listOf(1, null)).flatten().take(6).toList())
    }

    @Test
    fun aMutedPatternHasNoNotes() {
        val pats = patterns(beats = 4) {
            + repeat(1).sample("bd_haus").mute()
            + repeat(2).sample("claps")
        }

        assertEquals(listOf("claps", "claps"), pats.map { (it as Sample).name })
    }

    @Test
    fun ampAndTrackDressEveryNote() {
        val notes = repeat(1).sample("hat").amp(0.5).track(2).beats(2)
        val amps = repeat(1).sample("hat").amp(cycle(1.0, 0.25)).beats(3)

        assertEquals(listOf(0.5f to 2, 0.5f to 2), notes.map { it.amp to it.track })
        assertEquals(listOf(1.0f, 0.25f, 1.0f), amps.map(Note::amp))
    }

    @Test
    fun aPatternKeptInAValPlaysFromTheTopEachTimeItIsAdded() {
        for (pattern in listOf(8.of(1.0).phrase(), repeat(1).phrase(at = 0.5), cycle(1.0, 0.5).phrase(), cycle(listOf(0.5, 1.5)).phrase())) {
            val first = pattern.sample("a").beats(4)
            assertEquals(first, pattern.sample("a").beats(4))
            assertEquals(pattern.first().beat, first.first().beat)
        }
    }
}
