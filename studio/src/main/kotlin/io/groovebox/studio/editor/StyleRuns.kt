package io.groovebox.studio.editor

import io.groovebox.studio.script.Span

/** [length] characters drawn with the CSS classes [styles]. */
data class StyleRun(val length: Int, val styles: Set<String>)

/**
 * Lays the highlighter's spans and the diagnostics' marks over each other as runs of characters
 * with the same classes, which is the form the editor takes styles in. A string with an error in
 * it stays a string and is underlined as well, so both layers are kept rather than one winning; and
 * so are the glows of the notes that sound, laid over both.
 */
object StyleRuns {
    /** The CSS class of text under an error. */
    const val ERROR = "error"

    /** The CSS class of text under a warning. */
    const val WARNING = "warning"

    /**
     * Runs covering all [length] characters, with [spans], [marks] and then [glows] laid on them,
     * a glow over the ones before it in the list.
     */
    fun of(length: Int, spans: List<Span>, marks: List<Mark>, glows: List<Span> = emptyList()): List<StyleRun> {
        if (length == 0) return listOf(StyleRun(0, emptySet()))
        val token = laid(length, spans)
        val glow = laid(length, glows)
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
            if (i == length || token[i] != token[start] || severity[i] != severity[start] || glow[i] != glow[start]) {
                runs += StyleRun(i - start, styles(token[start], severity[start], glow[start]))
                start = i
            }
        }
        return runs
    }

    /** The part of [runs] from character [start] to [end], to restyle a word and not the whole script. */
    fun part(runs: List<StyleRun>, start: Int, end: Int): List<StyleRun> {
        val part = mutableListOf<StyleRun>()
        var from = 0
        for (run in runs) {
            val length = minOf(from + run.length, end) - maxOf(from, start)
            if (length > 0) part += StyleRun(length, run.styles)
            from += run.length
        }
        return part
    }

    private fun laid(length: Int, spans: List<Span>): Array<String?> {
        val styles = arrayOfNulls<String>(length)
        for (span in spans) {
            for (i in span.start.coerceAtLeast(0) until span.end.coerceAtMost(length)) styles[i] = span.style
        }
        return styles
    }

    private fun styles(token: String?, severity: Byte, glow: String?): Set<String> = buildSet {
        if (token != null) add(token)
        when (severity.toInt()) {
            1 -> add(WARNING)
            2 -> add(ERROR)
        }
        if (glow != null) add(glow)
    }
}
