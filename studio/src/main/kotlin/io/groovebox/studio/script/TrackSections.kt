package io.groovebox.studio.script

import io.groovebox.live.JamBuilder


/**
 * Where a script makes a track: from the [start] of its `track("name")` to the [end] of its block,
 * on the lines [first] to [last], counted from 0. The script's `master { }` is one too, a [master]
 * and not a track, as it has its effects, its knobs and its place in the score as a track does.
 */
data class TrackSection(val name: String, val start: Int, val end: Int, val first: Int, val last: Int, val master: Boolean = false) {
    /** How many lines the track's code is. */
    val lines: Int get() = last - first + 1
}

/** Finds the tracks in a script, so that the editor can put a band over each and fold its code. */
object TrackSections {
    private val TRACK = Regex("""\btrack\(\s*"([^"\\$\n]+)"|\bmaster\s*\{""")

    /**
     * The tracks [text] makes outright, by name in a string, in order. [spans] are the text's
     * colours, which tell its strings and comments from its code. A track made twice has its band at
     * the first, and one that begins on another's last line has none, as there is one band to a line.
     *
     * A block that is not closed, as while it is typed, ends where the next track begins.
     */
    fun of(text: String, spans: List<Span> = KotlinHighlighter.spans(text)): List<TrackSection> {
        val code = code(text, spans)
        val starts = TRACK.findAll(text).filter { !code[it.range.first].isWhitespace() }.toList()
        val sections = mutableListOf<TrackSection>()
        starts.forEachIndexed { i, match ->
            val limit = starts.getOrNull(i + 1)?.range?.first ?: text.length
            val master = match.groupValues[1].isEmpty()
            val name = if (master) JamBuilder.MASTER else match.groupValues[1]
            val start = match.range.first
            val end = if (master) closing(code, match.range.last, limit) ?: trimmed(code, limit) else end(code, text.indexOf('(', start), limit)
            val first = line(text, start)
            val section = TrackSection(name, start, end, first, maxOf(first, line(text, end)), master)
            if (sections.none { it.name == name || it.last >= first }) sections += section
        }
        return sections
    }

    /** [text] with its strings and comments blanked out, so a bracket in it is a bracket of the code. */
    fun code(text: String, spans: List<Span>): CharSequence {
        val code = StringBuilder(text)
        for (span in spans) {
            if (span.style !in QUOTED) continue
            for (i in span.start until span.end) if (code[i] != '\n') code.setCharAt(i, ' ')
        }
        return code
    }

    // the end of the call that opens at [open], with the block after it if there is one
    private fun end(code: CharSequence, open: Int, limit: Int): Int {
        val called = closing(code, open, limit) ?: return trimmed(code, limit)
        var next = called
        while (next < limit && code[next].isWhitespace()) next++
        if (next >= limit || code[next] != '{') return called
        return closing(code, next, limit) ?: trimmed(code, limit)
    }

    // past the bracket that closes the one at [open], or null if none does before [limit]
    private fun closing(code: CharSequence, open: Int, limit: Int): Int? {
        var depth = 0
        for (i in open until limit) {
            when (code[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return i + 1
            }
        }
        return null
    }

    private fun trimmed(code: CharSequence, limit: Int): Int {
        var end = limit
        while (end > 0 && code[end - 1].isWhitespace()) end--
        return end
    }

    private fun line(text: String, at: Int): Int = (0 until at.coerceAtMost(text.length)).count { text[it] == '\n' }

    private val QUOTED = setOf(KotlinHighlighter.STRING, KotlinHighlighter.COMMENT, KotlinHighlighter.REST)
}
