package io.groovebox.live.source

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class StatementsTest {
    private fun statement(text: String, line: Int) = Statements.of(text).at(line)?.let { text.substring(it.start, it.end) }
    private fun lit(text: String, line: Int) = Statements.of(text).at(line)?.let { text.substring(it.line.start, it.line.end) }

    @Test
    fun aBlocksLinesAreEachAStatementAndCommentsAndBlanksAreNone() {
        val text = "track(\"a\") {\n    // four\n\n    + repeat(1) // on the floor\n}"

        assertEquals("track(\"a\") {", statement(text, 1))
        assertNull(statement(text, 2))
        assertNull(statement(text, 3))
        assertEquals("+ repeat(1)", statement(text, 4))
        assertNull(statement(text, 9))
    }

    @Test
    fun openBracketsAndChainedCallsHoldTheLinesOfAStatementTogether() {
        val text = "+ a.params(\n    \"x\" to 1, // one\n)\n    // then\n    .low()\nval r = 0\n..4"

        for (line in 1..5) assertEquals("+ a.params(\n    \"x\" to 1, // one\n)\n    // then\n    .low()", statement(text, line))
        // only its first line is lit
        assertEquals("+ a.params(", lit(text, 5))
        assertEquals("val r = 0", statement(text, 6))
    }

    @Test
    fun aRawStringIsOneLiteralAndWhatLooksLikeCodeInAStringIsNone() {
        val text = "line(\"\"\"\n  0 ~ // (\n  1\n\"\"\").over(c)\ns(\"( // \\\" x\")\nnext"
        val statements = Statements.of(text)

        assertEquals(listOf(Literal("\n  0 ~ // (\n  1\n", 8, 1)), statements.at(4)!!.literals)
        assertEquals(listOf("( // \\\" x"), statements.at(5)!!.literals.map { it.content })
        assertEquals("next", statement(text, 6))
    }

    @Test
    fun aCallKnowsItsArgumentsAndNotTheCommasInsideThem() {
        val text = "+ cycle(1, f(2, 3), /* a, b */ { a, b -> a },\n    \"x, (y\",\n).repeat( -1.5 )"
        val calls = Statements.of(text).at(1)!!.calls

        assertEquals(
            listOf("f" to listOf("2", "3"), "cycle" to listOf("1", "f(2, 3)", "{ a, b -> a }", "\"x, (y\""), "repeat" to listOf("-1.5")),
            calls.map { call -> call.function to call.arguments.map { text.substring(it.start, it.end) } },
        )
    }

    @Test
    fun codeStillBeingTypedIsReadAsFarAsItGoes() {
        for (text in listOf("s(\"bd", "s(\"\"\"bd\n~", "/* a", "s('", "\"\\", ")))\na", "a(1, (", "a({ 1, )")) Statements.of(text)
        assertEquals("a", statement(")))\na", 2))
    }
}
