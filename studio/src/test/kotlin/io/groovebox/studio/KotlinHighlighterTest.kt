package io.groovebox.studio

import io.groovebox.studio.KotlinHighlighter.COMMENT
import io.groovebox.studio.KotlinHighlighter.DSL
import io.groovebox.studio.KotlinHighlighter.KEYWORD
import io.groovebox.studio.KotlinHighlighter.NUMBER
import io.groovebox.studio.KotlinHighlighter.STRING
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KotlinHighlighterTest {
    private fun words(text: String) =
        KotlinHighlighter.spans(text).map { text.substring(it.start, it.end) to it.style }

    @Test
    fun keywordsDslNamesNumbersAndStrings() {
        assertEquals(
            listOf("val" to KEYWORD, "Scale" to DSL, "\"C#\"" to STRING, "minor" to DSL, "0.5" to NUMBER),
            words("val s = Scale(\"C#\", minor, 0.5)"),
        )
    }

    @Test
    fun aKeywordInAStringOrACommentIsTheirs() {
        assertEquals(listOf("\"val if\"" to STRING, "// fun track" to COMMENT), words("\"val if\" // fun track"))
        assertEquals(listOf("/* val\n kick */" to COMMENT, "kick" to DSL), words("/* val\n kick */ kick"))
    }

    @Test
    fun aWordThatOnlyStartsLikeAKeywordIsPlain() {
        assertEquals(emptyList<Pair<String, String>>(), words("value fundamental iffy"))
    }

    @Test
    fun numbersInTheirKotlinForms() {
        assertEquals(
            listOf("0.2f", "1_000", "0x1F", "1e3", "10L").map { it to NUMBER },
            words("0.2f 1_000 0x1F 1e3 10L"),
        )
    }

    @Test
    fun aRangeIsTwoNumbersNotADecimal() {
        assertEquals(listOf("0" to NUMBER, "4" to NUMBER), words("0..4"))
    }

    @Test
    fun escapesStayInsideTheString() {
        assertEquals(listOf("\"a \\\" b\"" to STRING, "true" to KEYWORD), words("\"a \\\" b\" true"))
    }

    @Test
    fun anUnclosedStringEndsWithItsLine() {
        assertEquals(listOf("\"open" to STRING, "val" to KEYWORD), words("\"open\nval"))
    }

    @Test
    fun rawStringsSpanLines() {
        assertEquals(listOf("\"\"\"a\n\"b\"\"\"\"" to STRING), words("\"\"\"a\n\"b\"\"\"\""))
    }

    @Test
    fun anUnclosedCommentRunsToTheEnd() {
        assertEquals(listOf("/* val x = 1" to COMMENT), words("/* val x = 1"))
    }

    @Test
    fun theSampleScriptIsHighlightedThroughout() {
        val sample = ScriptFiles.sample()
        val spans = KotlinHighlighter.spans(sample)
        assertTrue(spans.zipWithNext().all { (a, b) -> a.end <= b.start }, "spans overlap")
        val styles = spans.map { it.style }.toSet()
        assertEquals(setOf(KEYWORD, DSL, NUMBER, STRING, COMMENT), styles)
    }
}
