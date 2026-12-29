package io.groovebox.live.melody

import io.groovebox.live.pattern.beats
import io.groovebox.live.pattern.synth
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.repeat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ChordSymbolTest {
    @Test
    fun theLoopEndsEvenWhenEveryStepFallsInASilentBar() {
        val durations = repeat(8).onEachIndexed { index, _ -> check(index < 2) { "Read past the loop" } }
        val steps = progression("- C").phrase(repeat(0), durations)
        assertTrue(steps.synth("lead").beats(8).isEmpty())
    }

    @Test
    fun readsANameAsALeadSheetWritesIt() {
        assertEquals(listOf(9, 0, 4, 7, 11), chord("Am9").pitchClasses)
        assertEquals(listOf(4, 8, 11, 2, 5), chord("E7b9").pitchClasses)
        assertEquals(listOf(10, 1, 5), chord("Bbm").pitchClasses)
        assertEquals(listOf(1, 4, 8, 11), chord("C#m7").pitchClasses)
        assertEquals(listOf(10, 1, 4, 8), chord("B♭m7b5").pitchClasses)
        assertEquals(listOf(0, 4, 7), chord("C").pitchClasses)
    }

    @Test
    fun aNameItCannotReadSaysWhatItCan() {
        val error = assertThrows<IllegalArgumentException> { chord("Hm7") }
        assertTrue("maj9" in error.message!!, error.message)
        assertThrows<IllegalArgumentException> { chord("Cmaj13") }
    }

    @Test
    fun tonesCountUpAndDownTheChordFromItsRoot() {
        val am9 = chord("Am9")
        assertEquals(69, am9.root())
        assertEquals(33, am9.root(from = E - 36))
        // A B C E G, then A again
        assertEquals(listOf(69, 71, 72, 76, 79, 81), (0..5).map { am9.tone(it) })
        assertEquals(listOf(67, 64), listOf(am9.tone(-1), am9.tone(-2)))
    }

    @Test
    fun aRichChordLeavesTheRootToTheBassThenTheFifth() {
        assertEquals(listOf(0, 4, 7, 11), chord("Am9").voicing(4))
        assertEquals(listOf(0, 7, 11), chord("Am9").voicing(3))
        assertEquals(listOf(0, 4, 7), chord("C").voicing(4))
        assertEquals(listOf(3, 10), chord("Cm7").voicing(2).sorted())
    }

    @Test
    fun aProgressionIsVoicedToMoveLittleRoundTheLoopNearTheRegisterAskedFor() {
        val chords = progression("Am9 Fmaj9 Dm9 E7b9")
        val voicings = Voicings.of(chords, voices = 4, around = G.low())
        voicings.forEachIndexed { index, voicing ->
            val chord = chords[index]!!
            assertEquals(4, voicing!!.size)
            assertTrue(voicing.all { chord.holds(it) }, "$chord as $voicing")
            assertTrue(abs(voicing.average() - G.low()) <= 4, "$chord as $voicing, far from g3")
            val next = voicings[(index + 1) % voicings.size]!!
            assertTrue(voicing.zip(next).all { (a, b) -> abs(a - b) <= 3 }, "$voicing to $next")
        }
    }

    @Test
    fun aVoicedProgressionHoldsEachChordForItsBeatsOverAndOver() {
        val notes = progression("C - G").voiced(beats = 2, gap = 0.5).synth("pad").beats(12)
        assertEquals(listOf(0.0, 0.0, 0.0, 4.0, 4.0, 4.0, 6.0, 6.0, 6.0, 10.0, 10.0, 10.0), notes.map { it.beat })
        assertTrue(notes.all { it.duration == 1.5 })
        assertEquals(emptyList<Any>(), progression("- -").voiced().synth("pad").beats(8))
    }

    private fun abs(x: Double) = kotlin.math.abs(x)
    private fun abs(x: Int) = kotlin.math.abs(x)

    @Test
    fun aPhraseCountsUpTheNotesOfTheChordUnderEachStep() {
        val steps = progression("Am Dm").phrase(cycle(0, 1, -1), cycle(1.5, 2.5)).take(4).toList()

        assertEquals(listOf(0.0, 1.5, 4.0, 5.5), steps.map { it.beat })
        assertEquals(listOf(1.5, 2.5, 1.5, 2.5), steps.map { it.dur })
        assertEquals(listOf(69, 72, 57, 62), steps.map { it.midinote.first() })
        // a register down, and between the beats
        val bass = progression("Am").phrase(repeat(0), repeat(1), at = 0.5, from = C - 24).take(2).toList()
        assertEquals(listOf(0.5 to 45, 1.5 to 45), bass.map { it.beat to it.midinote.first() })
    }

    @Test
    fun aRestInAPhraseLastsItsDurationAndABarWithNoChordIsSilent() {
        val steps = progression("Am -").phrase(sequenceOf(0, null, 0, 0, 0, 0), repeat(2)).toList()

        assertEquals(listOf(0.0, 8.0, 10.0), steps.map { it.beat })
        assertEquals(emptyList<Double>(), progression("- -").phrase(repeat(0), repeat(1)).map { it.beat }.toList())
    }
}
