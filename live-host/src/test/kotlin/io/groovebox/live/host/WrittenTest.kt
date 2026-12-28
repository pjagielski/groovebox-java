package io.groovebox.live.host

import io.groovebox.live.pattern.Note
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.TimeUnit

/**
 * Where a script's notes say they are written, through the real compiler: the lines a compiled
 * script knows are the compiler's to choose, so nothing less would show they are the right ones.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WrittenTest {
    private val host = KotlinScriptHost(warmUp = false)

    @AfterAll
    fun close() = host.close()

    /** The notes of the track `a` of [script], each with the text at its places, `|` before a line's. */
    private fun written(script: String): List<Pair<Double, List<String>>> = notes(script).map { note ->
        note.beat to note.written.places.map { (if (it.line) "|" else "") + script.substring(it.start, it.end) }
    }

    private fun notes(script: String): List<Note> {
        val result = host.evaluate(script).get(2, TimeUnit.MINUTES)
        return (result as? Evaluation.Success)?.jam?.tracks?.single { it.name == "a" }?.notes ?: error("$result")
    }

    @Test
    fun aDrumIsWrittenAtItsWordAndItsLevel() {
        val script = """
            beats = 4
            track("a") {
                + s("bd [sd hh]").amp("0.9 0.4")
            }
        """.trimIndent()

        assertEquals(listOf(0.0 to listOf("bd", "0.9"), 2.0 to listOf("sd", "0.4"), 3.0 to listOf("hh", "0.4")), written(script))
        // the word itself and not another like it
        assertEquals(listOf(script.indexOf("bd"), script.indexOf("sd"), script.indexOf("hh")), notes(script).map { it.written.places[0].start })
    }

    @Test
    fun aLineIsWrittenInItsRowsAndAtTheChordItIsOver() {
        val script = "beats = 8\nval chords = progression(\"Am9  Dm9\")\ntrack(\"a\") {\n    + line(\"\"\"\n        0 ~\n" +
            "        ~ 3\n    \"\"\").over(chords)\n        .synth(\"pluck\")\n        .params(\"cutoff\" to 800)\n}"

        assertEquals(listOf(0.0 to listOf("0", "Am9"), 6.0 to listOf("3", "Dm9")), written(script))
        assertEquals(listOf(script.indexOf("0 ~"), script.indexOf("3\n")), notes(script).map { it.written.places[0].start })
    }

    @Test
    fun aNotePastABarLineIsWrittenWhereItStands() {
        val script = "beats = 8\ntrack(\"a\") {\n    + s(\"\"\"\n        | bd@6 sd@10 | ~@14 hh@2 |\n    \"\"\")\n}"

        assertEquals(listOf(0.0 to listOf("bd"), 1.5 to listOf("sd"), 7.5 to listOf("hh")), written(script))
    }

    @Test
    fun aNoteFromPlainKotlinIsWrittenAtTheLineThatPlaysItAndARepeatedOneAtItsNumber() {
        val script = """
            beats = 1
            track("a") {
                val quiet = 0.5 // of 1
                + repeat(1)
                    .sample(kick, amp = quiet)
                + (0 until 1).map { Sample(0.5, 0.25, "kick") } // one more
            }
        """.trimIndent()

        assertEquals(
            listOf(0.0 to listOf("1"), 0.5 to listOf("|+ (0 until 1).map { Sample(0.5, 0.25, \"kick\") }")),
            written(script),
        )
    }

    @Test
    fun durationsAndDegreesAreWrittenAtTheirNumbers() {
        val script = """
            beats = 3
            val half = 0.5
            track("a") {
                + cycle(1.0, half, 1.5f).sample(kick).amp(cycle(0.9))
                + Scale(C, minor).phrase(degrees(cycle(0, -2)), repeat(1.5)).synth("pluck")
            }
        """.trimIndent()

        assertEquals(
            listOf(0.0 to listOf("1.0", "0.9"), 0.0 to listOf("0", "1.5"), 1.0 to listOf("half", "0.9"), 1.5 to listOf("1.5f", "0.9"), 1.5 to listOf("-2", "1.5")),
            written(script),
        )
    }

    @Test
    fun aCallWithTheNumberItselfIsFoundBeforeOneThatMightHaveGivenIt() {
        val script = "beats = 1\ntrack(\"a\") {\n    + Scale(C, minor).phrase(degrees(cycle(cycle(0..4).take(5).toList())), cycle(0.5)).synth(\"pluck\")\n}"

        assertEquals(listOf(0.0 to listOf("0.5"), 0.5 to listOf("0.5")), written(script))
    }

    @Test
    fun aPhraseOverChordsIsWrittenAtItsToneItsDurationAndItsChord() {
        val script = """
            beats = 8
            track("a") {
                + progression("Am9 Dm9")
                    .phrase(
                        cycle(
                            0, 3,
                            0, 1,
                        ),
                        cycle(1.5, 2.5),
                    )
                    .synth("pluck")
            }
        """.trimIndent()

        assertEquals(
            listOf(
                0.0 to listOf("0", "1.5", "Am9"), 1.5 to listOf("3", "2.5", "Am9"),
                4.0 to listOf("0", "1.5", "Dm9"), 5.5 to listOf("1", "2.5", "Dm9"),
            ),
            written(script),
        )
    }

    @Test
    fun aFigureIsWrittenAtItsNumbersEachTimeRound() {
        val script = "beats = 6\ntrack(\"a\") {\n    + cycle(2.of(0.5, 1.0).then(2).then(2.of(0.5))).sample(kick)\n}"
        val numbers = notes(script).map { it.written.places.single() }

        assertEquals(listOf("0.5", "1.0", "0.5", "1.0", "2", "0.5", "0.5"), numbers.map { script.substring(it.start, it.end) })
        assertEquals(numbers[0], numbers[2])
        // the last figure's number is its own and not the first one's
        assertEquals(script.lastIndexOf("0.5"), numbers[5].start)
    }

    @Test
    fun twoRepeatsAlikeOnALineAreEachTheirOwn() {
        val script = "beats = 1\ntrack(\"a\") {\n    + listOf(repeat(1).sample(kick), repeat(1).sample(snare))\n}"
        val first = script.indexOf("(1)") + 1

        assertEquals(listOf(first, script.indexOf("(1)", first) + 1), notes(script).map { it.written.places[0].start })
    }

    @Test
    fun aPadIsWrittenAtItsChordAndAtTheLineThatPlaysIt() {
        val script = """
            beats = 4
            val chords = progression("Am9")
            track("a") {
                + chords.voiced(voices = 1).synth("pad")
            }
        """.trimIndent()

        assertEquals(listOf(0.0 to listOf("Am9", "|+ chords.voiced(voices = 1).synth(\"pad\")")), written(script))
    }

    @Test
    fun twoPatternsAlikeOnALineAndOneGivenByAFunctionAreEachFound() {
        val script = """
            beats = 1
            fun hits(text: String) = s(text, beats = 1)
            track("a") {
                + listOf(s("bd", beats = 1), s("bd", beats = 1))
                + hits("sd")
            }
        """.trimIndent()
        val first = script.indexOf("\"bd\"") + 1

        assertEquals(
            listOf(first, script.indexOf("\"bd\"", first) + 1, script.indexOf("\"sd\"") + 1),
            notes(script).map { it.written.places[0].start },
        )
    }

    @Test
    fun aPatternPutTogetherAsTheScriptRunsIsWrittenAtItsLine() {
        val script = "beats = 1\nval n = 2\ntrack(\"a\") {\n    + s(\"bd*\$n\", beats = 1)\n}"

        assertEquals(listOf("|+ s(\"bd*\$n\", beats = 1)"), written(script).flatMap { it.second }.distinct())
    }
}
