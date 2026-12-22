package io.groovebox.live.source

/** A string literal of a script: its text, where that text begins, and the line, from 1, it begins on. */
internal data class Literal(val content: String, val start: Int, val line: Int)

/** A call in a script: the [function], the line, from 1, its name is on, and where each argument is. */
internal data class Call(val function: String, val line: Int, val arguments: List<Place>)

/**
 * A statement of a script, over as many lines as its parentheses and its chain of calls take:
 * where it is, from [start] to [end], and its first [line], which is lit for the notes it plays.
 */
class Statement internal constructor(
    val start: Int,
    val end: Int,
    val line: Place,
    internal val literals: List<Literal>,
    internal val calls: List<Call>,
) {
    operator fun contains(place: Place) = place.start >= start && place.end <= end
}

/**
 * A script cut into its statements, by its lines, brackets and strings alone. It is a scan and no
 * parser: braces do not hold a statement together, since a `track { }` block holds many, so a
 * block's lines are each their own unless a parenthesis is still open round them.
 */
internal class Statements private constructor(private val byLine: Array<Statement?>) {
    /** The statement on [line], counted from 1, or null for a line with no code. */
    fun at(line: Int): Statement? = byLine.getOrNull(line - 1)

    // what one line has of its own: its code without the space and the comment round it
    private class Line {
        var codeStart = -1
        var codeEnd = -1
        var open = false
        val literals = mutableListOf<Literal>()
        val calls = mutableListOf<Call>()

        fun code(start: Int, end: Int) {
            if (codeStart < 0) codeStart = start
            codeEnd = end
        }
    }

    // a bracket still open: the call it is of, if it is one, and its arguments so far
    private class Bracket(val function: String?, val line: Int) {
        val arguments = mutableListOf<Place>()
        private var start = -1
        private var end = -1

        fun code(from: Int, to: Int) {
            if (start < 0) start = from
            end = to
        }

        fun argumentEnds() {
            if (start >= 0) arguments += Place(start, end)
            start = -1
        }
    }

    companion object {
        fun of(text: String): Statements {
            val lines = scan(text)
            val byLine = arrayOfNulls<Statement>(lines.size)
            var first = 0
            while (first < lines.size) {
                if (lines[first].codeStart < 0) {
                    first++
                    continue
                }
                var last = first
                // on to the next line while a bracket or a string is open, or the next is a call on this
                while (last + 1 < lines.size && (lines[last].open || chained(text, lines, last + 1))) last++
                while (lines[last].codeStart < 0) last--
                val statement = Statement(
                    lines[first].codeStart, lines[last].codeEnd,
                    Place(lines[first].codeStart, lines[first].codeEnd, line = true),
                    (first..last).flatMap { lines[it].literals },
                    (first..last).flatMap { lines[it].calls },
                )
                for (i in first..last) byLine[i] = statement
                first = last + 1
            }
            return Statements(byLine)
        }

        // whether the first code from line on is a .call(), past blank lines and comments
        private fun chained(text: String, lines: List<Line>, line: Int): Boolean {
            val next = (line until lines.size).firstOrNull { lines[it].codeStart >= 0 } ?: return false
            val at = lines[next].codeStart
            return text.startsWith("?.", at) || (text[at] == '.' && text.getOrNull(at + 1) != '.')
        }

        private fun scan(text: String): List<Line> {
            val lines = mutableListOf(Line())
            val brackets = ArrayDeque<Bracket>()
            var depth = 0
            var i = 0

            fun code(start: Int, end: Int) {
                lines.last().code(start, end)
                brackets.lastOrNull()?.code(start, end)
            }
            // ends the line here, with whether the statement goes on past it
            fun newline(open: Boolean) {
                lines.last().open = open
                lines += Line()
            }
            // a string's or a comment's own lines, from i to end
            fun across(end: Int, code: Boolean) {
                var from = i
                while (i < end) {
                    if (text[i] == '\n') {
                        if (code && i > from) code(from, i)
                        newline(open = code || depth > 0)
                        from = i + 1
                    }
                    i++
                }
                if (code && end > from) code(from, end)
            }

            while (i < text.length) {
                val c = text[i]
                when {
                    c == '\n' -> {
                        newline(open = depth > 0)
                        i++
                    }
                    text.startsWith("//", i) -> i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    text.startsWith("/*", i) -> across(text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 2 }, code = false)
                    text.startsWith(RAW, i) -> {
                        val start = i + RAW.length
                        val close = text.indexOf(RAW, start).let { if (it < 0) text.length else it }
                        lines.last().literals += Literal(text.substring(start.coerceAtMost(close), close), start, lines.size)
                        across((close + RAW.length).coerceAtMost(text.length), code = true)
                    }
                    c == '"' || c == '\'' -> {
                        val close = quoted(text, i, c)
                        if (c == '"') lines.last().literals += Literal(text.substring(i + 1, close), i + 1, lines.size)
                        val end = if (close < text.length && text[close] == c) close + 1 else close
                        code(i, end)
                        i = end
                    }
                    else -> {
                        if (c == '(' || c == '[') depth++
                        if ((c == ')' || c == ']') && depth > 0) depth--
                        if (c == ')' || c == ']' || c == '}') brackets.removeLastOrNull()?.let { closed ->
                            closed.argumentEnds()
                            if (closed.function != null) lines[closed.line - 1].calls += Call(closed.function, closed.line, closed.arguments)
                        }
                        if (c == ',') {
                            // of the statement, but of no argument
                            brackets.lastOrNull()?.argumentEnds()
                            lines.last().code(i, i + 1)
                        } else if (!c.isWhitespace()) {
                            code(i, i + 1)
                        }
                        if (c == '(' || c == '[' || c == '{') brackets += Bracket(if (c == '(') nameBefore(text, i) else null, lines.size)
                        i++
                    }
                }
            }
            return lines
        }

        private fun nameBefore(text: String, bracket: Int): String? {
            var start = bracket
            while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_')) start--
            return text.substring(start, bracket).ifEmpty { null }
        }

        // where the string from [from] ends: at its closing quote, or the line's end without one
        private fun quoted(text: String, from: Int, quote: Char): Int {
            var i = from + 1
            while (i < text.length && text[i] != quote && text[i] != '\n') i += if (text[i] == '\\' && text.getOrNull(i + 1) != '\n') 2 else 1
            return i.coerceAtMost(text.length)
        }

        private const val RAW = "\"\"\""
    }
}
