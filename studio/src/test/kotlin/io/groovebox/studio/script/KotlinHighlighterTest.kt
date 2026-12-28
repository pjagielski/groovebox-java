package io.groovebox.studio.script

import io.groovebox.studio.script.KotlinHighlighter.COMMENT
import io.groovebox.studio.script.KotlinHighlighter.DSL
import io.groovebox.studio.script.KotlinHighlighter.KEYWORD
import io.groovebox.studio.script.KotlinHighlighter.NUMBER
import io.groovebox.studio.script.KotlinHighlighter.REST
import io.groovebox.studio.script.KotlinHighlighter.STRING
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
    fun anEverydayWordIsTheDslsOnlyWhereItIsCalled() {
        assertEquals(listOf("line" to DSL, "\"0\"" to STRING), words("line(\"0\")"))
        assertEquals(listOf("val" to KEYWORD, "0" to NUMBER), words("val line = s.length - 0"))
    }

    @Test
    fun theRestsOfAPatternAreTheirOwn() {
        assertEquals(listOf("\"bd " to STRING, "~" to REST, "~" to REST, "\"" to STRING), words("\"bd ~~\""))
        assertEquals(listOf("\"\"\"" to STRING, "~" to REST, "\n0\"\"\"" to STRING), words("\"\"\"~\n0\"\"\""))
        assertEquals(listOf("// ~" to COMMENT), words("// ~"))
        assertEquals(
            listOf("\"0" to STRING, "@6" to REST, " 3" to STRING, "@10" to REST, " " to STRING, "|" to REST, " 1" to STRING, "!2" to REST, "\"" to STRING),
            words("\"0@6 3@10 | 1!2\""),
        )
        // on their own they are a text's
        assertEquals(listOf("\"a@b!\"" to STRING), words("\"a@b!\""))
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
    fun theFirstScriptIsHighlightedThroughout() {
        val script = ScriptFiles.example(ScriptFiles.START_NAME)
        val spans = KotlinHighlighter.spans(script)
        assertTrue(spans.zipWithNext().all { (a, b) -> a.end <= b.start }, "spans overlap")
        val styles = spans.map { it.style }.toSet()
        assertEquals(setOf(KEYWORD, DSL, NUMBER, STRING, COMMENT), styles)
    }
}
