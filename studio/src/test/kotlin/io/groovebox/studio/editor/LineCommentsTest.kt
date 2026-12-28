package io.groovebox.studio.editor

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LineCommentsTest {
    // the text after the edit, with | where the caret is or [ ] round the selection
    private fun toggled(marked: String): String {
        val text = marked.replace("|", "").replace("[", "").replace("]", "")
        val (from, to) = if ('|' in marked) marked.indexOf('|').let { it to it }
        else marked.indexOf('[') to marked.indexOf(']') - 1
        val edit = LineComments.toggle(text, from, to)
        val after = text.substring(0, edit.start) + edit.replacement + text.substring(edit.end)
        return if (edit.anchor == edit.caret) after.substring(0, edit.caret) + "|" + after.substring(edit.caret)
        else after.substring(0, edit.anchor) + "[" + after.substring(edit.anchor, edit.caret) + "]" + after.substring(edit.caret)
    }

    @Test
    fun commentsTheCaretsLineAtItsIndentAndTheCaretMovesWithItsText() {
        assertEquals("a\n    // track(|\"x\")\nb", toggled("a\n    track(|\"x\")\nb"))
    }

    @Test
    fun takesTheCommentOffAgain() {
        assertEquals("a\n    track(|\"x\")\nb", toggled("a\n    // track(|\"x\")\nb"))
    }

    @Test
    fun takesOffAMarkWithNoSpaceAfterIt() {
        assertEquals("|bpm = 120", toggled("|//bpm = 120"))
    }

    @Test
    fun aCaretInTheIndentStaysWhereItIs() {
        assertEquals("  |  // x", toggled("  |  x"))
    }

    @Test
    fun aBlankLineAloneIsCommentedToTypeAfter() {
        assertEquals("// |", toggled("|"))
    }

    @Test
    fun commentsEverySelectedLineAtTheLeastIndentAndLeavesBlankLines() {
        assertEquals(
            "[// track(\"d\") {\n//     + kick\n\n// }]\nnext",
            toggled("track(\"d\") [{\n    + kick\n\n}]\nnext"),
        )
    }

    @Test
    fun aSelectionOfWholeLinesLeavesTheLineAfterItAlone() {
        assertEquals("[// a\n// b]\nc", toggled("[a\nb\n]c"))
    }

    @Test
    fun uncommentsOnlyWhenEveryWrittenLineIsCommented() {
        assertEquals("[// // a\n// b]", toggled("[// a\nb]"))
        assertEquals("[a\n\n  b]", toggled("[// a\n\n  // b]"))
    }
}
