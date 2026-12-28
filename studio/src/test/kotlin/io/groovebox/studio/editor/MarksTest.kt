package io.groovebox.studio.editor

import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Diagnostic.Severity.ERROR
import io.groovebox.live.host.Diagnostic.Severity.WARNING
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.FakeScriptHost
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MarksTest {
    private fun marked(text: String, vararg diagnostics: Diagnostic) =
        Marks.place(text, diagnostics.toList()).map { text.substring(it.start, it.end) to it.line }

    @Test
    fun aRangeCountsLinesAndColumnsFromOneWithAnExclusiveEnd() {
        assertEquals(listOf("bad" to 1), marked("val a = 1\nval bad = 2", Diagnostic(ERROR, "m", 2, 5, 2, 8)))
    }

    @Test
    fun aRangeMaySpanLines() {
        assertEquals(listOf("1\nval" to 0), marked("val a = 1\nval b", Diagnostic(ERROR, "m", 1, 9, 2, 4)))
    }

    @Test
    fun aLineWithNoColumnIsMarkedWhole() {
        assertEquals(listOf("second line" to 1), marked("first\nsecond line\nthird", Diagnostic(ERROR, "m", 2)))
    }

    @Test
    fun aMessageWithNoLineHasNoPlace() {
        assertEquals(emptyList<Pair<String, Int>>(), marked("text", Diagnostic(ERROR, "m")))
    }

    @Test
    fun aPointMarksTheWordItStarts() {
        assertEquals(listOf("track" to 0), marked("track(1)", Diagnostic(ERROR, "m", 1, 1)))
        assertEquals(listOf("(" to 0), marked("track(1)", Diagnostic(ERROR, "m", 1, 6, 1, 6)))
    }

    @Test
    fun aPointAtTheEndOfALineMarksTheCharacterBefore() {
        assertEquals(listOf("{" to 0), marked("track {\n", Diagnostic(ERROR, "expected }", 1, 8)))
    }

    @Test
    fun placesPastTheTextAreClampedIntoIt() {
        // the text was edited shorter after it was compiled
        assertEquals(listOf("b" to 1), marked("a\nb", Diagnostic(ERROR, "m", 9, 40, 9, 50)))
        assertEquals(listOf("long" to 0), marked("long", Diagnostic(ERROR, "m", 1, 1, 1, 99)))
    }

    @Test
    fun theFakeHostsErrorsLandOnTheWordError() {
        val text = "track(1)\n  play error here\ntrack error"
        val failure = FakeScriptHost().evaluate(text).get() as Evaluation.Failure
        assertEquals(listOf("error" to 1, "error" to 2), marked(text, *failure.diagnostics.toTypedArray()))
    }

    @Test
    fun theGutterPutsAnErrorBeforeAWarningOnTheSameLine() {
        val marks = Marks.place("val x = y", listOf(
            Diagnostic(WARNING, "unused", 1, 5, 1, 6),
            Diagnostic(ERROR, "unresolved", 1, 9, 1, 10),
        ))
        assertEquals(listOf("unresolved", "unused"), Marks.byLine(marks)[0]!!.map { it.diagnostic.message })
    }

    @Test
    fun theMarksUnderAnOffsetAreThoseCoveringIt() {
        val marks = Marks.place("val x = y", listOf(Diagnostic(ERROR, "unresolved", 1, 9, 1, 10)))
        assertEquals(listOf("unresolved"), Marks.at(marks, 8).map { it.diagnostic.message })
        assertEquals(emptyList<Mark>(), Marks.at(marks, 9))
    }
}
