package io.groovebox.studio.completion

import io.groovebox.live.host.Way
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.Span


/**
 * The call the caret is between the brackets of: the function [name], which ends where its bracket [open]s,
 * the [end] of what is in the brackets and they with it, its [arguments] so far, each by the name it is
 * given to or null, and which of them is the [current] one.
 */
data class CallAt(val name: String, val open: Int, val end: Int, val arguments: List<String?>, val current: Int) {
    /** Which of the parameters of [way] is being written, or -1 when it has none for it. */
    fun writing(way: Way): Int {
        arguments[current]?.let { given -> return way.parameters.indexOfFirst { it.name == given } }
        if (current < way.parameters.size) return current
        return if (way.parameters.lastOrNull()?.many == true) way.parameters.size - 1 else -1
    }

    /** Whether what is written so far may be a call of [way]. */
    fun mayBe(way: Way): Boolean = (arguments.size <= way.parameters.size || way.parameters.lastOrNull()?.many == true) &&
        arguments.all { given -> given == null || way.parameters.any { it.name == given } }

    companion object {
        /** The innermost call around [caret] in [text], coloured as [spans] say; null in a comment and in a block of its own. */
        fun of(text: String, spans: List<Span>, caret: Int): CallAt? {
            if (spans.any { it.style == KotlinHighlighter.COMMENT && it.start < caret && caret <= it.end }) return null
            // what is in a string or a comment is neither a bracket nor a comma
            val quiet = spans.filter { it.style in QUIET }
            val code = StringBuilder(text)
            for (span in quiet) for (i in span.start until span.end) if (code[i] != '\n') code[i] = QUIETED
            var deep = 0
            for (i in caret - 1 downTo 0) {
                when (code[i]) {
                    ')', ']', '}' -> deep++
                    '(', '[', '{' -> if (deep > 0) deep-- else {
                        // a lambda's block is code of its own, even one given to a call
                        if (code[i] != '(') return null
                        val name = code.substring(0, i).takeLastWhile { it.isLetterOrDigit() || it == '_' }
                        // brackets that only hold a sum together are part of the argument they are in
                        if (name.isEmpty()) continue
                        return call(code, name, i, caret)
                    }
                }
            }
            return null
        }

        private fun call(code: CharSequence, name: String, open: Int, caret: Int): CallAt? {
            if (name in KotlinHighlighter.keywords || name[0].isDigit() || DECLARING.containsMatchIn(code.substring(0, open))) return null
            val commas = mutableListOf(open)
            var deep = 0
            var end = open + 1
            while (end < code.length) {
                when (code[end]) {
                    '(', '[', '{' -> deep++
                    ')', ']', '}' -> if (deep-- == 0) break
                    ',' -> if (deep == 0) commas += end
                }
                end++
            }
            val closed = end < code.length && code[end] == ')'
            if (!closed) {
                // as while it is typed: it goes no further than its line, or it would take in the code after it
                val line = code.indexOf('\n', open).let { if (it < 0) code.length else it }
                if (caret > line) return null
                end = minOf(end, line)
                commas.removeAll { it >= end }
            }
            val arguments = commas.mapIndexed { i, from -> GIVEN.find(code.substring(from + 1, commas.getOrNull(i + 1) ?: end))?.groupValues?.get(1) }
            return CallAt(name, open, if (closed) end + 1 else end, arguments, commas.indexOfLast { it < caret })
        }

        private val QUIET = setOf(KotlinHighlighter.STRING, KotlinHighlighter.REST, KotlinHighlighter.COMMENT)
        private const val QUIETED = '\u0001'

        // the brackets of a function being made are no call of it
        private val DECLARING = Regex("""\b(?:fun|class)\s+(?:[\w.<>?]+\.)?\w+$""")
        private val GIVEN = Regex("""^[\s\u0001]*(\w+)\s*=(?!=)""")
    }
}

/** A piece of a line that tells what a call takes: one parameter, or none but the types of it, [current] when it is being written. */
data class HintPart(val text: String, val current: Boolean = false)

/** What a call takes, told in as few lines as it can be. */
object Hints {
    private const val TYPES = 3

    /**
     * A line for each of the [ways] that [call] may still be, or for all of them if it can be none. Those that
     * differ only in their types, as an effect set to a number and one that an LFO turns, share a line.
     */
    fun of(ways: List<Way>, call: CallAt): List<List<HintPart>> {
        val possible = ways.filter(call::mayBe).ifEmpty { ways }
        return possible.groupBy { way -> way.parameters.map { Triple(it.name, it.optional, it.many) } }.values.map { alike ->
            val writing = call.writing(alike.first())
            alike.first().parameters.mapIndexed { i, parameter ->
                val types = types(alike.map { it.parameters[i].type })
                HintPart("${parameter.name}: $types" + (if (parameter.many) ", …" else "") + if (parameter.optional) " = …" else "", i == writing)
            }
        }
    }

    private fun types(all: List<String>): String {
        val each = all.distinct().let { if ("Number" in it) it - NUMBERS else it }
        return each.take(TYPES).joinToString(" | ") + if (each.size > TYPES) " | …" else ""
    }

    // a Number takes them all
    private val NUMBERS = setOf("Int", "Long", "Float", "Double")
}
