package io.groovebox.studio.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NewLinesTest {
    private val before = """
        bpm = 120

        track("drums") {
            + repeat(1).sample(kick)
            + repeat(2).sample(clap)
        }
        track("bass") {
            + repeat(1).synth("acid")
            gain = 0.5
        }
    """.trimIndent()

    private fun new(after: String) = NewLines.of(before, after).map { after.lines()[it].trim() }

    @Test
    fun aLineChangedOrAddedIsNewAndNoOther() {
        assertEquals(listOf("gain = 0.7"), new(before.replace("0.5", "0.7")))
        assertEquals(listOf("+ repeat(4).sample(hat)"), new(before.replace("(clap)", "(clap)\n    + repeat(4).sample(hat)")))
    }

    @Test
    fun aTrackAddedIsNewWithTheBracketThatClosesIt() {
        assertEquals(listOf("track(\"pad\") {", "+ repeat(8).synth(\"pad\")", "}"),
            new(before + "\n\ntrack(\"pad\") {\n    + repeat(8).synth(\"pad\")\n}"))
    }

    @Test
    fun whereALineWasTakenOutTheLinesAroundItAreLit() {
        assertEquals(listOf("+ repeat(1).sample(kick)", "}"), new(before.replace("    + repeat(2).sample(clap)\n", "")))
        assertEquals(listOf("track(\"drums\") {"), new(before.replace("bpm = 120\n", "")))
    }

    @Test
    fun spaceIsNotNew() {
        // another line is changed, as with none all would be given
        assertEquals(listOf("gain = 0.7"), new(before.replace("0.5", "0.7").replace("    +", "  +").replace("track(\"bass", "\n\ntrack(\"bass")))
    }

    @Test
    fun theWholeScriptIsGivenWhenItIsTheFirstOrAnotherOrTheSameAgain() {
        val all = listOf(0, 2, 3, 4, 5, 6, 7, 8, 9)
        assertEquals(all, NewLines.of(null, before))
        assertEquals(all, NewLines.of(before, before))
        assertEquals(all, NewLines.of("bpm = 90\n\ntrack(\"lead\") {\n    + repeat(1)\n}", before))
    }
}
