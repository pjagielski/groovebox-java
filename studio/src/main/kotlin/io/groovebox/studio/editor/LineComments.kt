package io.groovebox.studio.editor

/**
 * What Ctrl+/ does to a script: comments out the lines the caret or the selection is on with
 * `//`, or, when every one of them is already commented, takes the comments off again, so the
 * same key mutes a track and brings it back. It is worked out on the text alone, for the editor
 * to apply as one edit, and so it can be tested without a window.
 *
 * The `//` goes at the indent of the least indented line, as IntelliJ puts it, so a commented
 * block keeps its shape and reads as code still. Blank lines are left as they are.
 */
object LineComments {
    private const val MARK = "//"

    /**
     * Replace [start] to [end] of the text with [replacement], then select from [anchor] to
     * [caret]; with no selection before, the two are the same and the caret stays on its line.
     */
    data class Edit(val start: Int, val end: Int, val replacement: String, val anchor: Int, val caret: Int)

    /** The edit that toggles the comments on the lines from [selectionStart] to [selectionEnd] of [text]. */
    fun toggle(text: String, selectionStart: Int, selectionEnd: Int): Edit {
        val from = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        val to = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        // a selection that ends at the start of a line, as one made by dragging over whole lines
        // does, leaves that line alone
        val last = if (to > from && text[to - 1] == '\n') to - 1 else to
        val start = text.lastIndexOf('\n', from - 1) + 1
        val end = text.indexOf('\n', last).let { if (it < 0) text.length else it }
        val lines = text.substring(start, end).split('\n')

        val written = lines.filter { it.isNotBlank() }
        val uncomment = written.isNotEmpty() && written.all { it.trimStart().startsWith(MARK) }
        val changed = if (uncomment) {
            lines.map(::uncommented)
        } else {
            val column = written.minOfOrNull(::indent) ?: 0
            // a blank line alone, the caret on it, is commented, to be typed after
            lines.map { if (it.isBlank() && written.isNotEmpty()) it else it.take(column) + "$MARK " + it.drop(column) }
        }
        val replacement = changed.joinToString("\n")

        if (from != to) return Edit(start, end, replacement, start, start + replacement.length)
        // the caret moves with the text after it on its own line, and not before the comment's start
        val line = lines.single()
        val column = from - start
        val newLine = changed.first()
        val caret = start + when {
            uncomment -> {
                val mark = line.indexOf(MARK)
                val removed = line.length - newLine.length
                if (column <= mark) column else maxOf(mark, column - removed)
            }
            column < indent(line) && line.isNotBlank() -> column
            else -> column + newLine.length - line.length
        }
        return Edit(start, end, replacement, caret, caret)
    }

    private fun indent(line: String) = line.takeWhile { it == ' ' || it == '\t' }.length

    // takes off the mark and the one space after it, as toggling it on put them there
    private fun uncommented(line: String): String {
        val mark = line.indexOf(MARK)
        if (mark < 0 || line.isBlank()) return line
        val after = mark + MARK.length
        val cut = if (after < line.length && line[after] == ' ') after + 1 else after
        return line.substring(0, mark) + line.substring(cut)
    }
}
