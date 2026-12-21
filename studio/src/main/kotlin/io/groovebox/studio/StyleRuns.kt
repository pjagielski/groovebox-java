package io.groovebox.studio

/** [length] characters drawn with the CSS classes [styles]. */
data class StyleRun(val length: Int, val styles: Set<String>)

/**
 * Lays the highlighter's spans and the diagnostics' marks over each other as runs of characters
 * with the same classes, which is the form the editor takes styles in. A string with an error in
 * it stays a string and is underlined as well, so both layers are kept rather than one winning.
 */
object StyleRuns {
    /** The CSS class of text under an error. */
    const val ERROR = "error"

    /** The CSS class of text under a warning. */
    const val WARNING = "warning"

    /** Runs covering all [length] characters, with [spans] and then [marks] laid on them. */
    fun of(length: Int, spans: List<Span>, marks: List<Mark>): List<StyleRun> {
        if (length == 0) return listOf(StyleRun(0, emptySet()))
        val token = arrayOfNulls<String>(length)
        for (span in spans) {
            for (i in span.start.coerceAtLeast(0) until span.end.coerceAtMost(length)) token[i] = span.style
        }
        // 0 nothing, 1 a warning, 2 an error: an error drawn over a warning hides it
        val severity = ByteArray(length)
        for (mark in marks) {
            val level: Byte = if (mark.error) 2 else 1
            for (i in mark.start.coerceAtLeast(0) until mark.end.coerceAtMost(length)) {
                if (severity[i] < level) severity[i] = level
            }
        }
        val runs = mutableListOf<StyleRun>()
        var start = 0
        for (i in 1..length) {
            if (i == length || token[i] != token[start] || severity[i] != severity[start]) {
                runs += StyleRun(i - start, styles(token[start], severity[start]))
                start = i
            }
        }
        return runs
    }

    private fun styles(token: String?, severity: Byte): Set<String> = buildSet {
        if (token != null) add(token)
        when (severity.toInt()) {
            1 -> add(WARNING)
            2 -> add(ERROR)
        }
    }
}
