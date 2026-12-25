package io.groovebox.studio.script

/** A range of the source, [start] inclusive and [end] exclusive, drawn in the CSS class [style]. */
data class Span(val start: Int, val end: Int, val style: String)

/**
 * Finds the keywords, strings, numbers, comments and the live DSL's names in Kotlin source, for
 * the editor to colour. It scans the text once, as a lexer would, rather than with a regex per
 * kind, so a keyword inside a string or a comment stays the string's or the comment's.
 *
 * It is a highlighter, not a parser: it never fails, and an unclosed string or comment simply
 * runs to the end of its line or of the text, which is what the reader sees while typing it.
 */
object KotlinHighlighter {
    const val KEYWORD = "keyword"
    const val STRING = "string"
    const val NUMBER = "number"
    const val COMMENT = "comment"
    const val DSL = "dsl"

    /**
     * What a pattern has beside its notes: rests `~`, bar lines `|`, and how long or how often a step
     * is, `@6` and `!3`. They are dim, so the notes stand out, and a length is not read as one.
     */
    const val REST = "rest"

    /** Kotlin's hard keywords, and the soft ones and modifiers a script is likely to use. */
    val keywords = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in",
        "interface", "is", "null", "object", "package", "return", "super", "this", "throw", "true",
        "try", "typealias", "typeof", "val", "var", "when", "while",
        "by", "catch", "constructor", "finally", "get", "import", "init", "set", "where",
        "abstract", "companion", "const", "data", "enum", "infix", "inline", "inner", "internal",
        "lateinit", "open", "operator", "override", "private", "protected", "public", "sealed",
        "suspend", "vararg",
    )

    /**
     * The live DSL's own names (docs/plans/kotlin-live.md, workstream A): its builders, its scales
     * and chords, and the box's drum voices. A name the DSL drops only loses its colour.
     */
    val dslNames = setOf(
        "patterns", "track", "repeat", "cycle", "phrase", "degrees", "toDegrees", "arp", "every",
        "amp", "params", "fx", "mute", "sample", "synth", "low", "high", "sharp", "flat",
        "Scale", "Chord", "Intervals", "LFO", "knob", "major", "minor", "pentatonic",
        "chord", "progression", "voiced", "tone", "root",
        "swing",
        "kick", "snare", "closedHat", "openHat", "clap", "fatKick",
        "bpm", "beats", "beatsPerBar", "gain", "jam",
        "lpf", "hpf", "dist", "krush", "djf", "waveDist", "reverb", "delay", "pan", "chop", "sounds",
        "master", "talkbox", "stutter", "beatRepeat",
    )

    /** The DSL's names that are everyday words or letters too: they are its own only where they are called. */
    val calledNames = setOf("s", "loop", "line", "over", "length", "bars", "of", "then", "dub", "crush", "dirty", "scatter")

    /** The spans of [text] worth a colour, in order and never overlapping. */
    fun spans(text: String): List<Span> {
        val spans = mutableListOf<Span>()
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            val start = i
            when {
                text.startsWith("//", i) -> {
                    i = lineEnd(text, i)
                    spans += Span(start, i, COMMENT)
                }
                text.startsWith("/*", i) -> {
                    val close = text.indexOf("*/", i + 2)
                    i = if (close < 0) n else close + 2
                    spans += Span(start, i, COMMENT)
                }
                text.startsWith("\"\"\"", i) -> {
                    val close = text.indexOf("\"\"\"", i + 3)
                    i = if (close < 0) n else close + 3
                    // a raw string ends at the last quote of a run: """a"""" holds a"
                    while (i < n && text[i] == '"') i++
                    string(text, start, i, spans)
                }
                c == '"' || c == '\'' -> {
                    i = quoted(text, i, c)
                    string(text, start, i, spans)
                }
                c.isDigit() -> {
                    i = number(text, i)
                    spans += Span(start, i, NUMBER)
                }
                c.isLetter() || c == '_' -> {
                    while (i < n && (text[i].isLetterOrDigit() || text[i] == '_')) i++
                    val word = text.substring(start, i)
                    when (word) {
                        in keywords -> spans += Span(start, i, KEYWORD)
                        in dslNames -> spans += Span(start, i, DSL)
                        in calledNames -> if (i < n && text[i] == '(') spans += Span(start, i, DSL)
                    }
                }
                else -> i++
            }
        }
        return spans
    }

    // a string, and what is not a note of the pattern it may be
    private fun string(text: String, start: Int, end: Int, spans: MutableList<Span>) {
        var from = start
        var i = start
        while (i < end) {
            var after = i + 1
            if (text[i] == '@' || text[i] == '!') while (after < end && text[after].isDigit()) after++
            if (text[i] == '~' || text[i] == '|' || after > i + 1) {
                if (i > from) spans += Span(from, i, STRING)
                spans += Span(i, after, REST)
                from = after
            }
            i = after
        }
        if (end > from) spans += Span(from, end, STRING)
    }

    private fun lineEnd(text: String, from: Int): Int {
        val newline = text.indexOf('\n', from)
        return if (newline < 0) text.length else newline
    }

    // a string or a character up to its closing quote, past escapes, and never past the line
    private fun quoted(text: String, from: Int, quote: Char): Int {
        var i = from + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                quote -> return i + 1
                '\n' -> return i
                else -> i++
            }
        }
        return text.length
    }

    // 42, 0.5, 1e3, 0x1F, 1_000, 0.2f, 10L; the dot only when a digit follows, so 0..4 is a range
    private fun number(text: String, from: Int): Int {
        var i = from
        val n = text.length
        if (text.startsWith("0x", i) || text.startsWith("0X", i)) {
            i += 2
            while (i < n && (text[i].isLetterOrDigit() || text[i] == '_')) i++
            return i
        }
        while (i < n && (text[i].isDigit() || text[i] == '_')) i++
        if (i + 1 < n && text[i] == '.' && text[i + 1].isDigit()) {
            i++
            while (i < n && (text[i].isDigit() || text[i] == '_')) i++
        }
        if (i < n && (text[i] == 'e' || text[i] == 'E')) {
            var j = i + 1
            if (j < n && (text[j] == '+' || text[j] == '-')) j++
            if (j < n && text[j].isDigit()) {
                i = j
                while (i < n && text[i].isDigit()) i++
            }
        }
        if (i < n && text[i] in "fFL") i++
        return i
    }
}
