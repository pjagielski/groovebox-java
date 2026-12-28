package io.groovebox.studio.editor

import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Diagnostic.Severity.ERROR
import io.groovebox.live.host.Diagnostic.Severity.WARNING
import io.groovebox.studio.editor.StyleRuns.ERROR as ERROR_STYLE
import io.groovebox.studio.editor.StyleRuns.WARNING as WARNING_STYLE
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.Span
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StyleRunsTest {
    @Test
    fun runsCoverEveryCharacter() {
        val text = "val x = \"a\" // b"
        val runs = StyleRuns.of(text.length, KotlinHighlighter.spans(text), emptyList())
        assertEquals(text.length, runs.sumOf { it.length })
        assertEquals(
            listOf(3 to setOf("keyword"), 5 to emptySet(), 3 to setOf("string"), 1 to emptySet(), 4 to setOf("comment")),
            runs.map { it.length to it.styles },
        )
    }

    @Test
    fun anErrorKeepsTheColourUnderIt() {
        val text = "val x"
        val marks = Marks.place(text, listOf(Diagnostic(ERROR, "m", 1, 2, 1, 5)))
        val runs = StyleRuns.of(text.length, KotlinHighlighter.spans(text), marks)
        assertEquals(
            listOf(1 to setOf("keyword"), 2 to setOf("keyword", ERROR_STYLE), 1 to setOf(ERROR_STYLE), 1 to emptySet()),
            runs.map { it.length to it.styles },
        )
    }

    @Test
    fun aGlowLiesOverTheColourAndAPartOfTheRunsIsTheSameRunsCut() {
        val runs = StyleRuns.of(6, listOf(Span(0, 6, "string")), emptyList(), listOf(Span(1, 5, "low"), Span(2, 4, "high")))
        val string = setOf("string")
        assertEquals(
            listOf(1 to string, 1 to string + "low", 2 to string + "high", 1 to string + "low", 1 to string),
            runs.map { it.length to it.styles },
        )
        assertEquals(listOf(1 to string + "high", 1 to string + "low"), StyleRuns.part(runs, 3, 5).map { it.length to it.styles })
    }

    @Test
    fun anErrorHidesAWarningUnderIt() {
        val marks = Marks.place("abcd", listOf(
            Diagnostic(WARNING, "w", 1, 1, 1, 5),
            Diagnostic(ERROR, "e", 1, 2, 1, 3),
        ))
        assertEquals(
            listOf(1 to setOf(WARNING_STYLE), 1 to setOf(ERROR_STYLE), 2 to setOf(WARNING_STYLE)),
            StyleRuns.of(4, emptyList(), marks).map { it.length to it.styles },
        )
    }

    @Test
    fun anEmptyTextIsOneEmptyRun() {
        assertEquals(listOf(StyleRun(0, emptySet())), StyleRuns.of(0, emptyList(), emptyList()))
    }
}
