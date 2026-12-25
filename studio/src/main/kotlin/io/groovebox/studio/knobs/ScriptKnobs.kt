package io.groovebox.studio.knobs

import io.groovebox.live.JamBuilder
import io.groovebox.live.engine.Knob
import io.groovebox.live.engine.KnobTurn
import io.groovebox.studio.mixer.FilterScale
import io.groovebox.studio.mixer.LevelScale
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.Span
import io.groovebox.studio.script.TrackSection
import io.groovebox.studio.script.TrackSections
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How a knob of the score turns: from [min] to [max], evenly or, for what is heard in ratios,
 * [exponential]ly, and how many [decimals] of its number go into the script. One with [names] stops
 * at whole numbers and is read by the name of each, and one that [tells] is read as that says. One
 * with a [centre] does nothing there, and catches the hand near it. Of a track's knobs the lowest
 * [rank]s are shown.
 */
data class KnobRange(
    val label: String, val min: Double, val max: Double, val decimals: Int, val rank: Int,
    val exponential: Boolean = false, val steps: Boolean = false, val names: List<String> = emptyList(),
    val centre: Double? = null, val tells: ((Double) -> String)? = null,
) {
    /** Where the knob stands for [value], from 0 to 1. */
    fun position(value: Double): Double {
        val within = value.coerceIn(min, max)
        return if (exponential) ln(within / min) / ln(max / min) else (within - min) / (max - min)
    }

    /** The number the script is given for the knob at [position], as it is written there. */
    fun written(position: Double): String {
        val at = position.coerceIn(0.0, 1.0)
        val turned = if (exponential) min * (max / min).pow(at) else min + at * (max - min)
        val value = if (centre != null && abs(turned - centre) < CATCH * (max - min)) centre else turned
        return "%.${decimals}f".format(Locale.ROOT, value).let { if (it.trim('-', '0', '.').isEmpty()) it.removePrefix("-") else it }
    }

    /** What the knob says under its dial for [value]. */
    fun read(value: Double): String =
        tells?.invoke(value) ?: names.getOrNull(value.roundToInt()) ?: "%.${decimals}f".format(Locale.ROOT, value)

    private companion object {
        // how much of the whole turn a centre reaches to either side
        const val CATCH = 0.02
    }
}

/**
 * A number in the script with a knob to it: which [knob] of the [track] it sets, how that turns, and
 * where, from [start] to [end], the number is now.
 */
data class ScriptKnob(val track: String, val knob: Knob, val range: KnobRange, val start: Int, val end: Int, val value: Number) {
    /** What the knob is called apart from its dial: "cutoff of bass", or only its name if the script gave it one. */
    val title: String get() = if (knob is Knob.Named) range.label else "${range.label} of $track"
}

/**
 * Finds the numbers of a track that a knob can turn: those written out as a synth's param, an
 * effect's, or the track's gain. A param that is worked out, or given a name for a number, has no one
 * number to change, and so no knob, unless the script makes one with `knob("bright", 800, 200..4000)`:
 * that has a knob wherever it is written, in a track or outside them all.
 */
object ScriptKnobs {
    /** The most knobs a track has beside its code. */
    const val MOST = 6

    /** The most the whole mix has: one for each of its effects, and another for where one is. */
    const val MOST_MASTER = 9

    /**
     * The knobs of the track in [section] of [text], in the order they are written. Of a param given
     * twice only the first has one, as it is the first that the engine plays.
     */
    fun of(text: String, spans: List<Span>, section: TrackSection): List<ScriptKnob> {
        val found = all(text, spans, section)
        val shown = found.sortedBy { it.range.rank }.take(if (section.master) MOST_MASTER else MOST).toSet()
        // those the script asks for are shown however many there are
        val named = named(text, spans).filter { it.start in section.start until section.end }.map { it.copy(track = section.name) }
        return (found.filter { it in shown } + named).sortedBy { it.start }
    }

    /**
     * The knobs the script makes outside its tracks, by the code between two of them, or before the first or after the
     * last, that they are written in. That code is a section too, from the line of its first knob on, though no track,
     * and is called what no track can be.
     */
    fun loose(text: String, spans: List<Span>, sections: List<TrackSection>): Map<TrackSection, List<ScriptKnob>> {
        val lines = text.lines()
        val starts = lines.runningFold(0) { at, line -> at + line.length + 1 }
        fun line(at: Int) = starts.indexOfLast { it <= at }
        val outside = named(text, spans).filter { knob -> sections.none { line(knob.start) in it.first..it.last } }
        return outside.groupBy { knob -> sections.count { it.last < line(knob.start) } }.map { (_, knobs) ->
            val first = line(knobs.first().start)
            val next = sections.firstOrNull { it.first > first }
            // the empty lines before a track are room for the knobs, and at the end of the script there are none to come
            val last = if (next != null) next.first - 1 else lines.indexOfLast { it.isNotBlank() }
            val name = "knob \"${knobs.first().range.label}\""
            val section = TrackSection(name, starts[first], starts[last] + lines[last].length, first, last)
            section to knobs.map { it.copy(track = name) }
        }.toMap()
    }

    // the knobs made with knob(…) all through the script; of two of one name, which it may not have, the first
    private fun named(text: String, spans: List<Span>): List<ScriptKnob> {
        val code = TrackSections.code(text, spans)
        return NAMED.findAll(text).filter { code.startsWith("knob", it.range.first) }.mapNotNull { made ->
            val (name, _, from, to) = made.destructured
            val value = number(made.groupValues[2]) ?: return@mapNotNull null
            val range = named(name, value, from, to) ?: return@mapNotNull null
            val at = made.groups[2]!!.range
            ScriptKnob("", Knob.Named(name), range, at.first, at.last + 1, value)
        }.distinctBy { it.knob }.toList()
    }

    // how a knob turns that is told only its ends, as the script has them
    private fun named(name: String, value: Number, from: String, to: String): KnobRange? {
        val (min, max) = listOf(number(from)?.toDouble() ?: return null, number(to)?.toDouble() ?: return null)
        if (min >= max) return null
        val whole = listOf(from, to).all { number(it) is Int } && value is Int
        val steps = whole && max - min <= MOST_STEPS
        // a hundred places at least from end to end, and no fewer decimals than the ends are written with
        val decimals = if (whole) 0 else maxOf(ceil(2 - log10(max - min)).toInt().coerceIn(1, 4),
            listOf(from, to).maxOf { it.trimEnd('f', 'F').substringAfter('.', "").length })
        // a frequency or a time is heard in ratios, and one that goes ten times over is taken for one
        return KnobRange(name, min, max, decimals, 0, exponential = !steps && min > 0 && max / min >= 10, steps = steps)
    }

    /** The number of the track's gain, for the fader on its pad; null if it has none, or one worked out. */
    fun gain(text: String, spans: List<Span>, section: TrackSection): ScriptKnob? =
        all(text, spans, section).firstOrNull { it.knob == Knob.Gain }

    /**
     * Where a track with no gain of its own can be given one, and what to write there for it to be
     * as loud as it is: on a line of its own at the top of the block, or in a block of one line after
     * its brace. Null when the track has a gain already, or no block.
     */
    fun roomForGain(text: String, spans: List<Span>, section: TrackSection): Pair<Int, String>? {
        val code = TrackSections.code(text, spans)
        if (GAIN_SET.findAll(code.subSequence(0, section.end), section.start).any { open(code, it.range.first, section) == null }) return null
        return roomFor("gain = 1.0", text, code, section)
    }

    /** The number of the filter over the whole mix, for its pad; null if the script has none, or one worked out. */
    fun filter(text: String, spans: List<Span>, sections: List<TrackSection>): ScriptKnob? =
        sections.firstOrNull { it.master }?.let { all(text, spans, it) }?.firstOrNull { it.knob == KnobTurn.FILTER }

    /**
     * Where a script with no filter over the mix can be given one, and what to write there for it to be
     * open: in its `master { }`, or in one of its own at the end, as the mix comes after all the tracks.
     * Null when there is a filter already.
     */
    fun roomForFilter(text: String, spans: List<Span>, sections: List<TrackSection>): Pair<Int, String>? {
        val code = TrackSections.code(text, spans)
        val section = sections.firstOrNull { it.master }
        if (section == null) {
            val blank = "\n".repeat((2 - text.takeLastWhile { it == '\n' }.length).coerceAtLeast(0))
            return text.length to (if (text.isBlank()) "" else blank) + "${JamBuilder.MASTER} {\n    $OPEN_FILTER\n}\n"
        }
        if (FILTER_SET.containsMatchIn(code.subSequence(section.start, section.end))) return null
        return roomFor(OPEN_FILTER, text, code, section)
    }

    // the top of the section's block, and [statement] as it is written there
    private fun roomFor(statement: String, text: String, code: CharSequence, section: TrackSection): Pair<Int, String>? {
        val brace = brace(code, section) ?: return null
        val end = text.indexOf('\n', brace)
        if (end < 0 || end >= section.end || code.substring(brace + 1, end).isNotBlank()) return brace + 1 to " $statement;"
        fun indent(line: String) = line.takeWhile { it == ' ' || it == '\t' }
        val next = text.substring(end + 1, section.end).lineSequence().firstOrNull { it.isNotBlank() && it.trim() != "}" }
        val own = indent(text.substring(text.lastIndexOf('\n', section.start) + 1))
        return end to "\n" + (next?.let(::indent) ?: "$own    ") + statement
    }

    // the brace that opens the track's block, after the parentheses of its call
    private fun brace(code: CharSequence, section: TrackSection): Int? {
        var depth = 0
        for (i in section.start until section.end) {
            when (code[i]) {
                '(' -> depth++
                ')' -> depth--
                '{' -> if (depth == 0) return i
            }
        }
        return null
    }

    private fun all(text: String, spans: List<Span>, section: TrackSection): List<ScriptKnob> {
        val code = TrackSections.code(text, spans)
        val found = LinkedHashMap<Knob, ScriptKnob>()
        for (span in spans) {
            if (span.style != KotlinHighlighter.NUMBER || span.start < section.start || span.end > section.end) continue
            val start = if (negative(code, span.start)) span.start - 1 else span.start
            if (!alone(code, span.end)) continue
            val knob = knob(text, code, start, section) ?: continue
            val range = range(knob) ?: continue
            val value = number(text.substring(start, span.end)) ?: continue
            found.putIfAbsent(knob, ScriptKnob(section.name, knob, range, start, span.end, value))
        }
        return found.values.toList()
    }

    /** The number [written] in the script, whole if it has no dot, as Kotlin reads it. */
    fun number(written: String): Number? {
        val plain = written.replace("_", "").trimEnd('f', 'F', 'L')
        return plain.toIntOrNull() ?: plain.toDoubleOrNull()
    }

    // a minus that is the number's own, and not one between two
    private fun negative(code: CharSequence, at: Int): Boolean {
        if (at == 0 || code[at - 1] != '-') return false
        val before = code.subSequence(0, at - 1).trimEnd()
        return before.isEmpty() || before.last() in "=(," || before.endsWith(" to")
    }

    // whether the number ends what it is given for, rather than begins a sum
    private fun alone(code: CharSequence, end: Int): Boolean {
        var next = end
        while (next < code.length && (code[next] == ' ' || code[next] == '\t')) next++
        return next >= code.length || code[next] in ",)};\n\r"
    }

    private fun knob(text: String, code: CharSequence, start: Int, section: TrackSection): Knob? {
        val before = text.substring(maxOf(section.start, start - LONGEST_NAME), start)
        val named = PAIR.find(before)?.groupValues?.get(1)
        val given = GIVEN.find(before)?.groupValues?.get(1)
        val open = open(code, start, section)
        if (open == null) return if (given == "gain") Knob.Gain else null
        val function = CALL.find(text.substring(section.start, open))?.groupValues?.get(1) ?: return null
        if (section.master) {
            // the first of an effect's params is as often given with no name
            val param = given ?: MASTER[function]?.keys?.first()?.takeIf { text.substring(open + 1, start).isBlank() }
            return param?.let { Knob.Master(function, it) }
        }
        return when {
            function == "params" && named != null -> Knob.Param(named)
            function == "fx" && named != null ->
                FIRST.find(text.substring(open + 1, start))?.let { Knob.Effect(it.groupValues[1], named) }
            given != null -> Knob.Effect(function, given)
            else -> null
        }
    }

    // the parenthesis the number is in, or null if it is in the track's block itself
    private fun open(code: CharSequence, at: Int, section: TrackSection): Int? {
        var depth = 0
        for (i in at - 1 downTo section.start) {
            when (code[i]) {
                ')', ']', '}' -> depth++
                '{', '[' -> if (depth-- == 0) return null
                '(' -> if (depth-- == 0) return i
            }
        }
        return null
    }

    private fun range(knob: Knob): KnobRange? = when (knob) {
        Knob.Gain -> GAIN
        is Knob.Param -> PARAMS[knob.name]
        is Knob.Effect -> EFFECTS[knob.effect]?.get(knob.param)
        is Knob.Master -> MASTER[knob.effect]?.get(knob.param)
        // its range is written beside it
        is Knob.Named -> null
    }

    private const val LONGEST_NAME = 60
    private const val MOST_STEPS = 24
    private const val WRITTEN = """(-?\d[\d_]*(?:\.\d[\d_]*)?[fFL]?)"""
    private val NAMED = Regex("""\bknob\s*\(\s*(?:name\s*=\s*)?"([^"\\$\n]+)"\s*,\s*(?:value\s*=\s*)?$WRITTEN\s*,\s*""" +
        """(?:range\s*=\s*)?$WRITTEN\s*\.\.\s*$WRITTEN\s*,?\s*\)""")
    private val PAIR = Regex(""""(\w+)"\s+to\s+$""")
    private val GAIN_SET = Regex("""\bgain\s*=(?!=)""")
    private const val OPEN_FILTER = "djf(cutoff = 0.5)"
    private val FILTER_SET = Regex("""\bdjf\s*\(""")
    private val GIVEN = Regex("""\b(\w+)\s*=\s*$""")
    private val CALL = Regex("""(\w+)\s*$""")
    private val FIRST = Regex("""^\s*"(\w+)"""")

    // how far each turns is as on the box, whose knobs these are too
    private val GAIN = KnobRange("gain", 0.0, LevelScale.MOST, 2, 5)
    private val RESONANCE = KnobRange("resonance", 0.0, 0.95, 2, 2)
    private val CUTOFF = KnobRange("cutoff", 40.0, 18_000.0, 0, 1, exponential = true)
    private val ENVELOPE = KnobRange("envAmount", -4_000.0, 8_000.0, 0, 3)
    private val DECAY = KnobRange("decay", 0.01, 4.0, 2, 12, exponential = true)
    private val SUSTAIN = KnobRange("sustain", 0.0, 1.0, 2, 14)
    private val RELEASE = KnobRange("release", 0.01, 4.0, 2, 9, exponential = true)
    private val PAN = KnobRange("pan", -1.0, 1.0, 2, 11)
    private val PARAMS = mapOf(
        "pan" to PAN,
        "cutoff" to CUTOFF, "resonance" to RESONANCE, "res" to RESONANCE, "envAmount" to ENVELOPE, "start" to ENVELOPE,
        "detune" to KnobRange("detune", 0.0, 60.0, 1, 4),
        "drive" to KnobRange("drive", 0.0, 2.0, 2, 8),
        "attack" to KnobRange("attack", 0.001, 2.0, 3, 13, exponential = true),
        "decay" to DECAY, "dec" to DECAY, "sustain" to SUSTAIN, "sus" to SUSTAIN, "release" to RELEASE, "rel" to RELEASE,
        "sub" to KnobRange("sub", 0.0, 1.0, 2, 15),
        "wave" to KnobRange("wave", 0.0, 2.0, 0, 16, steps = true, names = listOf("saw", "square", "sine")),
        "voices" to KnobRange("voices", 1.0, 7.0, 0, 17, steps = true),
        "vibrato" to KnobRange("vibrato", 0.0, 50.0, 1, 18),
        "vibratoRate" to KnobRange("vibrato rate", 0.1, 12.0, 2, 19, exponential = true),
        "motion" to KnobRange("motion", 0.0, 1.0, 2, 20),
        "keyTrack" to KnobRange("key track", 0.0, 60.0, 1, 21),
    )
    private val DELAY = KnobRange("delay", 0.0, 1.0, 2, 6)
    private val ECHO = KnobRange("feedback", 0.0, 0.95, 2, 22)
    private val ECHO_TIME = KnobRange("echo", 0.125, 2.0, 3, 23)
    private val ECHO_TAIL = KnobRange("echo time", 0.5, 16.0, 1, 22, exponential = true)
    private val REVERB = KnobRange("reverb", 0.0, 1.0, 2, 7)
    private val SIZE = KnobRange("size", 0.0, 1.0, 2, 24)
    private val DAMP = KnobRange("damp", 0.0, 1.0, 2, 25)
    private val FILTER = mapOf(
        "cutoff" to CUTOFF.copy(label = "filter", rank = 6), "res" to RESONANCE.copy(label = "filter res", rank = 10),
        "resonance" to RESONANCE.copy(label = "filter res", rank = 10))
    private val EFFECTS = mapOf(
        "lpf" to FILTER, "ladder" to FILTER, "hpf" to FILTER, "pan" to mapOf("pos" to PAN),
        "djf" to mapOf("cutoff" to KnobRange("dj filter", 0.0, 1.0, 2, 6), "res" to KnobRange("dj res", 0.0, 1.0, 2, 26)),
        "dist" to mapOf("drive" to KnobRange("dist", 0.0, 2.0, 2, 8)),
        "waveDist" to mapOf("shape" to KnobRange("fold", 0.0, 2.0, 2, 8)),
        "delay" to mapOf("mix" to DELAY, "level" to DELAY, "echo" to ECHO_TIME, "feedback" to ECHO,
            "echotime" to ECHO_TAIL, "beats" to ECHO_TIME, "tone" to KnobRange("tone", 0.0, 1.0, 2, 26)),
        "reverb" to mapOf("mix" to REVERB, "drywet" to REVERB, "level" to REVERB.copy(label = "reverb level", rank = 24),
            "size" to SIZE, "room" to SIZE, "damp" to DAMP, "damping" to DAMP),
        "duck" to mapOf("depth" to KnobRange("duck", 0.0, 1.0, 2, 10), "millis" to KnobRange("duck ms", 20.0, 1_000.0, 0, 27, exponential = true)),
        "crush" to mapOf("crush" to KnobRange("crush", 0.0, 1.0, 2, 11)),
        "krush" to mapOf("bits" to KnobRange("bits", 1.0, 16.0, 0, 11, steps = true), "crush" to KnobRange("krush", 1.0, 16.0, 1, 11)),
    )

    // the effects over the whole mix, by the params of each with the one it is all about first
    private fun amount(label: String, rank: Int) = mapOf("amount" to KnobRange(label, 0.0, 1.0, 2, rank))
    private fun repeats(label: String, rank: Int) = linkedMapOf(
        "times" to KnobRange(label, 1.0, 16.0, 0, rank, steps = true),
        "at" to KnobRange("$label at", 0.0, 31.0, 0, rank + 10, steps = true),
        "length" to KnobRange("$label for", 1.0, 8.0, 0, rank + 20, steps = true))
    private val VOWELS = listOf("a", "e", "i", "o", "u")
    private val MASTER = mapOf(
        // finer than a track's, as the pad's hand sweeps it too
        "djf" to mapOf("cutoff" to KnobRange("filter", 0.0, 1.0, 3, 1, centre = FilterScale.OFF, tells = FilterScale::tells)),
        "dub" to amount("dub", 2), "crush" to amount("crush", 3), "dirty" to amount("dirty", 4),
        "talkbox" to mapOf("vowel" to KnobRange("talkbox", 0.0, 1.0, 2, 5,
            tells = { VOWELS[(it.coerceIn(0.0, 1.0) * (VOWELS.size - 1)).roundToInt()] })),
        "stutter" to repeats("stutter", 6), "beatRepeat" to repeats("repeat", 7),
        "scatter" to mapOf("chance" to KnobRange("scatter", 0.0, 1.0, 2, 8)),
    )
}
