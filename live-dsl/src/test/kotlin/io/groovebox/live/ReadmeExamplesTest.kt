package io.groovebox.live

import io.groovebox.live.melody.*
import io.groovebox.live.melody.Intervals.*
import io.groovebox.live.param.*
import io.groovebox.live.pattern.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * punkt's README examples, written as the README has them, with the imports a `*.live.kts` gets
 * by default. They compile, which is the point, and they play what the README says they do.
 */
class ReadmeExamplesTest {

    @Test
    fun minimalExample() {
        val notes = patterns(beats = 8) {
            + repeat(1).sample("bd_haus")
        }

        assertEquals((0..7).map(Int::toDouble), notes.map(Note::beat))
    }

    @Test
    fun fourOnTheFloor() {
        val notes = patterns(beats = 8) {
            + repeat(1).sample("bd_haus") // every beat starting from 0
            + repeat(2).sample("claps", at = 1.0) // every even beat, starting from 1
            + repeat(1).sample("hat_2", at = 0.5, amp = 0.5f) // every beat, starting from 0.5
        }

        val beats = notes.groupBy({ (it as Sample).name }, Note::beat)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0), beats["bd_haus"])
        assertEquals(listOf(1.0, 3.0, 5.0, 7.0), beats["claps"])
        // the README's table stops at 6.5, but 7.5 is inside eight beats and punkt played it too
        assertEquals(listOf(0.5, 1.5, 2.5, 3.5, 4.5, 5.5, 6.5, 7.5), beats["hat_2"])
    }

    @Test
    fun shapeOfYouBassline() {
        val scale = Scale(C.sharp(), minor)

        val notes = patterns(beats = 8) {
            + scale.low()
                .phrase(
                    degrees(listOf(0,-4,-2,-1).flatMap { listOf(it,it,it) }),
                    cycle(0.75, 0.75, 0.5))
                .synth("tr808", amp = 0.2f)
        }

        assertEquals(
            listOf(0.0, 0.75, 1.5, 2.0, 2.75, 3.5, 4.0, 4.75, 5.5, 6.0, 6.75, 7.5),
            notes.map(Note::beat))
        // C#, F#, A, B, an octave below the scale
        assertEquals(
            listOf(49, 49, 49, 42, 42, 42, 45, 45, 45, 47, 47, 47),
            notes.map { it.computeForBar(0) })
    }

    @Test
    fun tb303PentatonicArpeggioWithLfo() {
        val pentatonic = Scale(C.sharp(), pentatonic)
        val lfo = LFO(1000, 3200, length = 1.5)

        val notes = patterns(beats = 8) {
            + pentatonic.low()
                .phrase(degrees(cycle(cycle((0..4)).take(10).toList())), cycle(0.25))
                .synth("tb303", amp = 0.2f)
                .params("sus" to 0.3, "dec" to 0.2, "start" to 100)
                .params("cutoff" to lfo)
        }

        assertEquals(32, notes.size)
        val first = notes.first() as Synth
        assertEquals(setOf("sus", "dec", "start", "cutoff"), first.params.keys)
        assertEquals(Value.Dynamic(lfo), first.params["cutoff"])
    }

    @Test
    fun chordProgressionWithLeadSynth() {
        val scale = Scale(C.sharp(), minor)
        val progression = listOf(Chord.I, Chord.IV, Chord.VI, Chord.VII)

        val notes = patterns(beats = 8) {
            + scale
                .phrase(
                    progression.flatMap { listOf(it, null, it) }.toDegrees(),
                    cycle(1.0, 0.25, 0.75)
                )
                .synth("lead", amp = 0.25f)
                .params("cutoff" to 1500)
        }

        // a triad on each of 0, 1.25, 2, 3.25, ...: the null between is a quarter beat's rest
        assertEquals(
            listOf(0.0, 1.25, 2.0, 3.25, 4.0, 5.25, 6.0, 7.25),
            notes.map(Note::beat).distinct())
        assertEquals(24, notes.size)
    }
}
