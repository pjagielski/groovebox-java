package io.groovebox.studio.completion

import io.groovebox.live.host.Suggestion
import io.groovebox.live.host.Suggestion.Call
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.Span
import io.groovebox.studio.script.TrackSection


/** What a string of a script names, where the compiler sees only a string. */
sealed interface Named {
    /** A synth, as in `synth("acid")`. */
    data object Synth : Named

    /** A drum or a one-shot recording, as in `sample("bd")`. */
    data object Sample : Named

    /** A recorded loop, as in `loop("break", 16)`. */
    data object Loop : Named

    /** A param of a synth, as in `params("cutoff" to 800)`. */
    data object SynthParam : Named

    /** An effect, as in `fx("krush")`. */
    data object Effect : Named

    /** A param of the effect [effect], as in `fx("lpf", "cutoff" to 800)`. */
    data class EffectParam(val effect: String) : Named
}

/**
 * The word being written at the caret, from [start] to [end], with [typed] of it before the caret. In
 * a string that names something it is what the string says so far, and [named] is what it names.
 */
data class Typing(val start: Int, val end: Int, val typed: String, val named: Named? = null) {
    companion object {
        /** The word at [caret] of [text], coloured as [spans] say, or null where there is none to complete: a comment or a text. */
        fun at(text: String, spans: List<Span>, caret: Int): Typing? {
            val inside = spans.firstOrNull { it.start < caret && caret <= it.end }
            if (inside?.style == KotlinHighlighter.COMMENT) return null
            // a pattern's rests part its string into many spans, and none of the names here has one
            if (inside?.style == KotlinHighlighter.STRING && !(caret == inside.end && closes(text, inside))) {
                if (text[inside.start] != '"' || text.startsWith("\"\"\"", inside.start)) return null
                val named = named(text, spans, inside.start) ?: return null
                val start = inside.start + 1
                val end = caret + text.substring(caret, inside.end).takeWhile { it.isLetterOrDigit() || it in "_-" }.length
                return Typing(start, end, text.substring(start, caret), named)
            }
            if (inside?.style == KotlinHighlighter.REST) return null
            val typed = text.substring(0, caret).takeLastWhile(::ofAName)
            // 1.5f is a number, whatever letters it has
            if (typed.firstOrNull()?.isDigit() == true) return null
            return Typing(caret - typed.length, caret + text.substring(caret).takeWhile(::ofAName).length, typed)
        }

        /** Whether the names after the dot before [start] of [text] are worth asking for: not in `0.5` nor in `0..4`. */
        fun followsADot(text: String, start: Int): Boolean {
            val before = text.getOrNull(start - 2) ?: return false
            return text[start - 1] == '.' && (ofAName(before) || before in ")]}\"" || before.isWhitespace())
        }

        private fun ofAName(c: Char) = c.isLetterOrDigit() || c == '_'

        private fun closes(text: String, string: Span) = string.end - string.start > 1 && text[string.end - 1] == '"'

        // what the string whose quote is at [quote] names, by the call it is given to and its place there
        private fun named(text: String, spans: List<Span>, quote: Int): Named? {
            val quiet = spans.filter { it.style == KotlinHighlighter.STRING || it.style == KotlinHighlighter.REST || it.style == KotlinHighlighter.COMMENT }
            var i = quote - 1
            var deep = 0
            var commas = 0
            // the code right before the string, comments left out
            var before: Char? = null
            while (i >= 0) {
                val skipped = quiet.lastOrNull { i in it.start until it.end }
                if (skipped != null) {
                    if (skipped.style != KotlinHighlighter.COMMENT) before = before ?: '"'
                    i = skipped.start - 1
                    continue
                }
                if (!text[i].isWhitespace()) before = before ?: text[i]
                when (text[i]) {
                    ')', ']', '}' -> deep++
                    '(', '[', '{' -> if (deep-- == 0) break
                    ',' -> if (deep == 0) commas++
                }
                i--
            }
            if (i < 0 || text[i] != '(') return null
            // the first word of an argument is a name, and what follows its `to` is not
            if (before != '(' && before != ',') return null
            return when (text.substring(0, i).trimEnd().takeLastWhile(::ofAName)) {
                "synth" -> Named.Synth.takeIf { commas == 0 }
                "sample" -> Named.Sample.takeIf { commas == 0 }
                "loop" -> Named.Loop.takeIf { commas == 0 }
                "params" -> Named.SynthParam
                "fx" -> if (commas == 0) Named.Effect else
                    spans.firstOrNull { it.start > i && it.style == KotlinHighlighter.STRING }
                        ?.let { Named.EffectParam(text.substring(it.start, it.end).trim('"')) }
                else -> null
            }
        }
    }
}

/** What is put in place of a [Typing], and how far into it the caret is then. */
data class Completed(val text: String, val caret: Int)

/** A name to pick, with how it is called and in how many other ways, [more], it may be. */
data class Offer(val suggestion: Suggestion, val more: Int = 0) {
    /** The text that writes this in place of [typing] in [text]: with its brackets, unless they are there already. */
    fun completing(text: String, typing: Typing): Completed {
        val name = suggestion.name
        val next = text.getOrNull(typing.end)
        // a name in a string ends its string, and the caret leaves it
        if (typing.named != null) return Completed(if (next == '"') name else "$name\"", name.length + 1)
        return when {
            suggestion.parameter -> if (text.substring(typing.end).trimStart().startsWith("=")) Completed(name, name.length)
                else Completed("$name = ", name.length + 3)
            suggestion.call == Call.NONE || next == '(' || text.startsWith(" {", typing.end) -> Completed(name, name.length)
            suggestion.call == Call.EMPTY -> Completed("$name()", name.length + 2)
            suggestion.call == Call.BLOCK -> Completed("$name {  }", name.length + 3)
            name in NAMING -> Completed("$name(\"\")", name.length + 2)
            else -> Completed("$name()", name.length + 1)
        }
    }

    private companion object {
        // those that are given a name first, which is then offered in its turn
        val NAMING = setOf("synth", "sample", "loop", "params", "fx")
    }
}

/**
 * Puts what the compiler suggests in the order a jam is written in: what the call it is in takes, by its
 * names, the DSL's names and the script's own, then the rest of Kotlin, of which there are hundreds at any dot, then what is hardly ever meant.
 */
object Suggestions {
    /** [found] as offers, one for each name, the likely ones first and otherwise by the alphabet. */
    fun rank(found: List<Suggestion>, text: String): List<Offer> {
        val own = DECLARED.findAll(text).map { it.groupValues[1] }.toSet()
        return found.filterNot { it.name == "repeat" && it.signature == LOOPING }
            .groupBy { it.name to it.parameter }
            .map { (named, ways) -> Offer(ways.maxBy { it.call == Call.ARGUMENTS }, if (named.second) 0 else ways.size - 1) }
            .sortedWith(compareBy({ rank(it.suggestion, own) }, { it.suggestion.name.lowercase() }))
    }

    /** Those of [offers] that [typed] may be the beginning of, then those it is found in. */
    fun matching(offers: List<Offer>, typed: String): List<Offer> {
        val (begun, others) = offers.partition { it.suggestion.name.startsWith(typed, ignoreCase = true) }
        return if (typed.length < 2) begun else begun + others.filter { it.suggestion.name.contains(typed, ignoreCase = true) }
    }

    /**
     * What to ask the compiler about [typing] in [text], and at which place of it: the script without the
     * word, so that the answer holds however the word goes on, and without the other tracks, which
     * have no say in it and take as long to read as they are long.
     */
    fun question(text: String, sections: List<TrackSection>, typing: Typing): Pair<String, Int> {
        val asked = StringBuilder(text)
        var at = typing.start
        asked.delete(typing.start, typing.end)
        for (section in sections.sortedByDescending { it.start }) {
            val alone = text.substring(0, section.start).substringAfterLast('\n').isBlank()
            if (!alone || typing.start in section.start..section.end) continue
            // what is cut lies before the word or after it, and the word was taken out of neither
            val moved = if (section.start > typing.start) typing.end - typing.start else 0
            asked.delete(section.start - moved, section.end - moved)
            if (section.end <= typing.start) at -= section.end - section.start
        }
        return asked.toString() to at
    }

    /**
     * Whether [letter], a bracket or a quote typed at [column] of [line], is there already: written with a
     * name that was picked, so that typing it again only goes past it.
     */
    fun isThere(line: String, column: Int, letter: String): Boolean = when {
        line.getOrNull(column)?.toString() != letter -> false
        letter == ")" -> line.count { it == ')' } >= line.count { it == '(' }
        letter == "\"" -> column > 0 && line.count { it == '"' } % 2 == 0 && line.take(column).count { it == '"' } % 2 == 1
        else -> false
    }

    /** The folders the script takes recordings from, but for those commented out. */
    fun folders(text: String, spans: List<Span>): List<String> {
        val comments = spans.filter { it.style == KotlinHighlighter.COMMENT }
        return SOUNDS.findAll(text).filter { found -> comments.none { found.range.first in it.start until it.end } }
            .map { it.groupValues[1] }.toList()
    }

    private fun rank(of: Suggestion, own: Set<String>) = when {
        of.parameter -> -1
        of.keyword || of.name in OF_ANYTHING -> 2
        of.name in own || of.name in first -> 0
        else -> 1
    }

    // the DSL's names that the editor has no colour for
    private val QUIET = setOf("chords", "muted", "inversion", "timevars")

    /** The names of the DSL, which come before the rest of Kotlin. */
    val first: Set<String> = KotlinHighlighter.dslNames + KotlinHighlighter.calledNames + QUIET

    private val OF_ANYTHING = setOf("equals", "hashCode", "toString")

    // Kotlin's own repeat, which only says a thing again: in a jam it is the pattern that is meant
    private const val LOOPING = "(Int, (Int) -> Unit)"
    private val DECLARED = Regex("""\b(?:val|var|fun)\s+(\w+)""")
    private val SOUNDS = Regex("""\bsounds\(\s*"([^"\n]+)"\s*\)""")
}
