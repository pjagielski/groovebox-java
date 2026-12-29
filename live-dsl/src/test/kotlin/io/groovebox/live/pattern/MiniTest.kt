package io.groovebox.live.pattern

import io.groovebox.live.melody.C
import io.groovebox.live.melody.Scale
import io.groovebox.live.melody.Intervals.minor
import io.groovebox.live.melody.line
import io.groovebox.live.melody.progression
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration

class MiniTest {
    @Test
    fun aLineCanFirstMeetAChordAfterAFractionalBarOfRest() {
        val notes = line("0", beats = 0.5).over(progression("- C"), beats = 0.5).synth("lead").beats(2)
        assertEquals(listOf(0.5, 1.5), notes.map { it.beat })
    }

    @Test
    fun aPatternOfDrumsIsABarOverAndOverUnderTheBoxsShortNames() {
        assertEquals(
            listOf(Sample(0.0, 1.0, "kick"), Sample(2.0, 1.0, "snare"), Sample(4.0, 1.0, "kick"), Sample(6.0, 1.0, "snare")),
            s("bd ~ sd ~").beats(8),
        )
        assertEquals(listOf("closedHat", "openHat", "clap", "fatKick", "rim_1"), s("hh oh cp fbd rim_1").beats(4).map { it.name })
        // a row may last any number of beats
        assertEquals(listOf(0.0, 1.0, 2.0), s("bd", beats = 1).beats(3).map { it.beat })
    }

    @Test
    fun theRowsOfAPatternAreItsBarsInTurnAndBlankOnesAreNone() {
        val beats = s("""

            bd ~ ~ ~
            ~ ~ ~ bd
        """).beats(16).map { it.beat }

        assertEquals(listOf(0.0, 7.0, 8.0, 15.0), beats)
    }

    @Test
    fun aBarLineIsTheEndOfABarAsTheEndOfALineIs() {
        fun beats(pattern: String) = line(pattern).over(progression("Am Dm")).take(8).map { it.beat to it.midinote.first() }.toList()

        assertEquals(beats("0@6 3@10\n~@14 0@2\n1\n2"), beats("0@6 3@10 | ~@14 0@2\n| 1 | 2 |"))
        assertEquals(listOf(0.0, 1.5, 7.5), beats("0@6 3@10 | ~@14 0@2").take(3).map { it.first })
        assertTrue("empty" in assertThrows(IllegalArgumentException::class.java) { s("bd | | sd") }.message!!)
    }

    @Test
    fun levelsAndLengthsAreReadWhereEachNoteFallsAndARestSilencesOrLeavesIt() {
        assertEquals(listOf(0.5f, 0.25f, 0.5f, 0.25f), s("hh*4").amp("[0.5 0.25]*2").beats(4).map { it.amp })
        assertEquals(listOf(0f, 1f), s("bd bd").amp("~ 1").beats(4).map { it.amp })
        // a note played a little late still has the level of its step
        assertEquals(listOf(1f, 0.5f), s("hh hh", beats = 0.5).swing(0.02).amp("1 0.5", beats = 0.5).beats(0.5).map { it.amp })
        assertEquals(listOf(2.0, 0.5), line("0 0").over(Scale(C, minor)).length("~ 0.5").take(2).map { it.dur }.toList())
        assertEquals(listOf(0.1, 0.4, 0.1), repeat(1).phrase().length(cycle(0.1, 0.4)).take(3).map { it.dur }.toList())
        assertEquals(listOf(0.1, 0.1), line("0 0").over(Scale(C, minor)).length(0.1).take(2).map { it.dur }.toList())
    }

    @Test
    fun aSwingIsLateBetweenTheBeatsOfItsGridOnly() {
        assertEquals(listOf(0.0, 0.27, 0.5, 0.77), s("hh*4", beats = 1).swing(0.02).beats(1).map { it.beat })
        assertEquals(listOf(0.0, 0.6, 1.0, 1.6), s("hh*8").swing(0.1, step = 0.5).beats(2).map { it.beat })
    }

    @Test
    fun aLineCountsUpTheNotesOfTheChordOfItsBar() {
        val steps = line("0 1 ~ -1").over(progression("Am Dm")).takeWhile { it.beat < 8 }.toList()

        assertEquals(listOf(69, 72, 64, 62, 65, 57), steps.map { it.midinote.first() })
        assertEquals(listOf(0.0, 1.0, 3.0, 4.0, 5.0, 7.0), steps.map { it.beat })
        // the register is where the root is looked for from
        assertEquals(57, line("0").over(progression("Am"), from = 48).first().midinote.first())
    }

    @Test
    fun aLineOverAScaleIsItsDegrees() {
        assertEquals(listOf(60, 63, 58), line("0 2 -1").over(Scale(C, minor)).take(3).map { it.midinote.first() }.toList())
    }

    @Test
    fun barsAreCountedFromOneAndEndThePattern() {
        val steps = line("0").over(progression("Am")).bars(2..3)
        assertEquals(listOf(4.0, 8.0), steps.map { it.beat }.toList())
    }

    @Test
    fun aPatternWithNothingToPlayEndsRatherThanSearchingForANote() {
        assertTimeoutPreemptively(Duration.ofSeconds(5)) {
            assertTrue(s("~ ~").beats(8).isEmpty())
            assertTrue(line("0").over(listOf(null)).synth("pluck").beats(8).isEmpty())
            // notes in the second bar only, where there is no chord
            assertTrue(line("~\n0").over(progression("Am -")).synth("pluck").beats(8).isEmpty())
        }
    }

    @Test
    fun aMistakeIsToldWithTheRowItIsIn() {
        val open = assertThrows(IllegalArgumentException::class.java) { s("bd sd\n[bd sd") }
        assertTrue("[bd sd" in open.message!!, open.message)
        assertTrue("loud" in assertThrows(IllegalArgumentException::class.java) { s("bd").amp("loud") }.message!!)
        assertTrue("c4" in assertThrows(IllegalArgumentException::class.java) { line("0 c4") }.message!!)
        assertThrows(IllegalArgumentException::class.java) { s("  ") }
    }
}
