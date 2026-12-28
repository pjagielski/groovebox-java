package io.groovebox.studio.editor

import io.groovebox.live.host.Diagnostic


/**
 * A diagnostic placed in the text: [start] inclusive and [end] exclusive as offsets, and [line]
 * the 0-based paragraph its gutter mark goes on.
 */
data class Mark(val start: Int, val end: Int, val line: Int, val diagnostic: Diagnostic) {
    /** Whether the mark is an error rather than a warning. */
    val error get() = diagnostic.severity == Diagnostic.Severity.ERROR
}

/**
 * Turns a script's diagnostics, which count lines and columns from 1, into offsets in the text
 * the editor holds. The compiler saw the text as it was when evaluated; the editor may have
 * changed since, so every place is clamped into the text rather than trusted.
 */
object Marks {
    /**
     * The marks of [diagnostics] in [text]. A diagnostic with no line belongs to no place and is
     * left to the status line; one with a line and no column marks the whole line; one with no
     * width marks the word it starts, or one character, so there is something to underline.
     */
    fun place(text: String, diagnostics: List<Diagnostic>): List<Mark> {
        val starts = lineStarts(text)
        return diagnostics.mapNotNull { d ->
            val line = d.line ?: return@mapNotNull null
            val index = (line - 1).coerceIn(0, starts.size - 1)
            val lineEnd = lineEnd(text, starts, index)
            if (d.column == null) {
                return@mapNotNull Mark(starts[index], lineEnd, index, d)
            }
            val start = (starts[index] + d.column!! - 1).coerceIn(starts[index], lineEnd)
            val endIndex = ((d.endLine ?: line) - 1).coerceIn(index, starts.size - 1)
            val end = d.endColumn?.let {
                (starts[endIndex] + it - 1).coerceIn(starts[endIndex], lineEnd(text, starts, endIndex))
            } ?: start
            when {
                end > start -> Mark(start, end, index, d)
                widen(text, start, lineEnd) > start -> Mark(start, widen(text, start, lineEnd), index, d)
                // at the end of a line, such as a missing brace: the character before it
                start > starts[index] -> Mark(start - 1, start, index, d)
                else -> Mark(start, start, index, d)
            }
        }
    }

    /** The 0-based lines with a mark on them, an error over a warning, for the gutter. */
    fun byLine(marks: List<Mark>): Map<Int, List<Mark>> =
        marks.groupBy { it.line }.mapValues { (_, on) -> on.sortedByDescending { it.error } }

    /** The marks over the character at [offset], errors first, for a tooltip under the mouse. */
    fun at(marks: List<Mark>, offset: Int): List<Mark> =
        marks.filter { offset >= it.start && offset < it.end }.sortedByDescending { it.error }

    private fun lineStarts(text: String): IntArray {
        val starts = mutableListOf(0)
        text.forEachIndexed { i, c -> if (c == '\n') starts += i + 1 }
        return starts.toIntArray()
    }

    private fun lineEnd(text: String, starts: IntArray, index: Int) =
        if (index + 1 < starts.size) starts[index + 1] - 1 else text.length

    // the word at start, or the one character there; start itself at the end of the line
    private fun widen(text: String, start: Int, lineEnd: Int): Int {
        var end = start
        while (end < lineEnd && (text[end].isLetterOrDigit() || text[end] == '_')) end++
        return when {
            end > start -> end
            start < lineEnd -> start + 1
            else -> start
        }
    }
}
