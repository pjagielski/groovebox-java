package io.groovebox.live.melody

import io.groovebox.live.pattern.Rests
import io.groovebox.live.pattern.Step
import io.groovebox.live.pattern.StepSequence
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.counting
import io.groovebox.live.pattern.phrase
import io.groovebox.live.pattern.placed
import io.groovebox.live.source.ScriptSource
import io.groovebox.live.source.Written
import kotlin.math.abs
import kotlin.math.floor

/**
 * A chord by its name, as a lead sheet writes it: `Am9`, `Fmaj9`, `E7b9`, `C#m7`. Unlike [Chord],
 * which is degrees of whatever scale plays it, a symbol says the notes outright, so a progression
 * can be written as it is said and the scale left out.
 *
 * Its [tone]s are what a line over it is written in: 0 is the root, 1 the next note of the chord
 * up, -1 the next one down, so a melody that keeps to the chord reads as small numbers and
 * follows the chords as they change.
 */
class ChordSymbol(
    /** The name as it was written. */
    val name: String,
    /** The root's pitch class, 0 for C up to 11 for B. */
    val rootClass: Int,
    /** The notes above the root, in semitones, the root's 0 first: a ninth is 14. */
    val intervals: List<Int>,
    /** Where the script names the chord, which every note played over it is written at too. */
    val written: Written = Written.NOWHERE,
) {
    /** The chord's pitch classes, the root's first, each once. */
    val pitchClasses: List<Int> = intervals.map { Math.floorMod(rootClass + it, 12) }.distinct()

    /** The root in the octave from [from] up: with C, the root between middle C and the B above it. */
    fun root(from: Int = C): Int = from + Math.floorMod(rootClass - from, 12)

    /** Whether [pitch] is a note of the chord, in whatever octave. */
    fun holds(pitch: Int): Boolean = Math.floorMod(pitch, 12) in pitchClasses

    /**
     * The chord's [n]th note from its root, [root] of [from]: counted up the chord's notes for a
     * positive [n], down for a negative one, over as many octaves as it takes.
     */
    fun tone(n: Int, from: Int = C): Int {
        var pitch = root(from)
        var left = n
        while (left > 0) if (holds(++pitch)) left--
        while (left < 0) if (holds(--pitch)) left++
        return pitch
    }

    /**
     * The pitch classes a chord of [voices] notes plays: all of them if there are no more, else
     * without the root first, which the bass plays, then without the fifth, which adds least.
     */
    fun voicing(voices: Int): List<Int> {
        require(voices > 0) { "A chord needs a voice at least: $voices" }
        var classes = pitchClasses
        if (classes.size > voices) classes = classes.drop(1)
        if (classes.size > voices) classes = classes.filter { Math.floorMod(it - rootClass, 12) !in FIFTHS }
        return classes.take(voices)
    }

    override fun toString() = name

    companion object {
        private val FIFTHS = setOf(6, 7, 8)
        private val LETTERS = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

        /** What a name may say after its root, and the notes each stacks on it. */
        val QUALITIES: Map<String, List<Int>> = linkedMapOf(
            "" to listOf(0, 4, 7),
            "m" to listOf(0, 3, 7),
            "dim" to listOf(0, 3, 6),
            "aug" to listOf(0, 4, 8),
            "sus2" to listOf(0, 2, 7),
            "sus4" to listOf(0, 5, 7),
            "6" to listOf(0, 4, 7, 9),
            "m6" to listOf(0, 3, 7, 9),
            "7" to listOf(0, 4, 7, 10),
            "maj7" to listOf(0, 4, 7, 11),
            "m7" to listOf(0, 3, 7, 10),
            "mmaj7" to listOf(0, 3, 7, 11),
            "m7b5" to listOf(0, 3, 6, 10),
            "dim7" to listOf(0, 3, 6, 9),
            "7sus4" to listOf(0, 5, 7, 10),
            "add9" to listOf(0, 4, 7, 14),
            "9" to listOf(0, 4, 7, 10, 14),
            "maj9" to listOf(0, 4, 7, 11, 14),
            "m9" to listOf(0, 3, 7, 10, 14),
            "7b9" to listOf(0, 4, 7, 10, 13),
            "7#9" to listOf(0, 4, 7, 10, 15),
        )

        /** The chord [name] names; a name it cannot read fails with what it can. */
        fun parse(name: String, written: Written = Written.NOWHERE): ChordSymbol {
            // ♯ and ♭ as they are printed, + and ° as they are often written
            val text = name.trim().replace('♯', '#').replace('♭', 'b')
            val letter = LETTERS[text.firstOrNull()?.uppercaseChar()]
                ?: throw IllegalArgumentException(unknown(name))
            var rest = text.substring(1)
            var root = letter
            // no quality starts with a b, so a b after the letter is always a flat
            when {
                rest.startsWith("#") -> { root++; rest = rest.substring(1) }
                rest.startsWith("b") -> { root--; rest = rest.substring(1) }
            }
            val quality = when (rest) {
                "+" -> "aug"
                "°" -> "dim"
                "M7", "Δ7", "Δ" -> "maj7"
                "min" -> "m"
                "-" -> "m"
                "-7" -> "m7"
                else -> rest
            }
            val intervals = QUALITIES[quality] ?: throw IllegalArgumentException(unknown(name))
            return ChordSymbol(name.trim(), Math.floorMod(root, 12), intervals, written.over(name.trim()))
        }

        private fun unknown(name: String) =
            "Unknown chord \"$name\": a root from A to G, # or b if it has one, and one of " +
                QUALITIES.keys.joinToString(" ") { if (it.isEmpty()) "(major)" else it }
    }
}

/** The chord [name] names, as `chord("Am9")`. */
fun chord(name: String): ChordSymbol =
    ChordSymbol.parse(name, Written.word(ScriptSource.current()?.literal(name), 0, name.length))

/**
 * The chords of [names], as a lead sheet writes them, one a space apart: `"Am9 Fmaj9 Dm9 E7b9"`.
 * A `-` is a bar with no chord, a null in the list, which [voiced] leaves silent.
 */
fun progression(names: String): List<ChordSymbol?> {
    val source = ScriptSource.current()?.literal(names)
    return Regex("\\S+").findAll(names).map { word ->
        val name = word.value
        if (name == "-") null
        else ChordSymbol.parse(name, Written.word(source, word.range.first, name.length))
    }.toList()
}

/**
 * The chords played as a pad would play them, each for [beats] and held for [beats] less [gap],
 * over and over: [voices] notes to a chord, in the register round [around], and voiced so that
 * the voices move as little as they can from each chord to the next, round the loop too.
 *
 * ```
 * + progression("Am9 Fmaj9 Dm9 E7b9").voiced(around = G.low()).synth("pad", amp = 0.5)
 * ```
 */
fun List<ChordSymbol?>.voiced(beats: Number = 4, voices: Int = 4, around: Int = C, gap: Number = 0.0): StepSequence {
    require(isNotEmpty()) { "A progression needs a chord or a rest at least" }
    val length = beats.toDouble()
    val held = length - gap.toDouble()
    require(held > 0) { "A chord held for $beats beats less a gap of $gap is not held at all" }
    val voicings = Voicings.of(this, voices, around)
    // rests alone would be an endless sequence that never yields a note, and cutting it to the
    // loop's length would wait for one for ever
    if (voicings.all { it == null }) return emptySequence()
    return counting().flatMap { index ->
        val voicing = voicings[index % size] ?: emptyList()
        val written = this[index % size]?.written ?: Written.NOWHERE
        voicing.asSequence().map { Step(index * length, held, TimeVarMidiNote(it), written) }
    }
}

/**
 * Steps playing the notes [tones] of the chords for [durations], taken in pairs, as [Scale.phrase]
 * plays degrees: 0 is the root of the chord under the step, the first of it at or above [from], and
 * 1 the next note of that chord up. Each chord lasts [beats], over and over, and the first step is
 * [at] the given beat. A null tone, or a bar with no chord, is a rest that lasts its duration, and
 * the phrase ends when either sequence runs out.
 *
 * ```
 * + progression("Am9 Fmaj9").phrase(cycle(0, 3), cycle(1.5, 2.5)).synth("pluck")
 * ```
 */
fun List<ChordSymbol?>.phrase(
    tones: Sequence<Int?>, durations: Sequence<Number?>, at: Double = 0.0, from: Int = C, beats: Number = 4,
): StepSequence {
    // with no chord at all it would be searched for a note for ever
    if (all { it == null }) return emptySequence()
    // the steps of the durations alone, and then the note each plays, where there is one
    val steps = durations.phrase(at).zip(tones.placed())
    return sequence {
        val rests = Rests()
        for ((step, placed) in steps) {
            val (tone, written) = placed
            val chord = this@phrase[floor(step.beat / beats.toDouble() + 1e-9).toInt() % size]
            if (tone == null || chord == null) {
                if (rests.endLoop(step.beat)) break
            } else {
                yield(step.copy(midinote = TimeVarMidiNote(chord.tone(tone, from)), written = written + step.written + chord.written))
            }
        }
    }
}

/**
 * How a progression is voiced: of the ways each chord can be stacked in close position near the
 * register asked for, the ones whose voices move least from chord to chord, the last back to the
 * first, with a pull towards the register so the loop does not wander up or down.
 */
internal object Voicings {
    // what a semitone of the chord's middle away from the register asked for costs, against a
    // semitone that a voice moves: enough to keep the pad where it was asked, not to make it leap
    private const val REGISTER = 0.5

    fun of(chords: List<ChordSymbol?>, voices: Int, around: Int): List<List<Int>?> {
        val played = chords.withIndex().filter { it.value != null }
        if (played.isEmpty()) return chords.map { null }
        val choices = played.map { stacks(it.value!!.voicing(voices), around) }
        fun register(v: List<Int>) = REGISTER * abs(v.average() - around)

        var best: Pair<Double, List<List<Int>>>? = null
        // each way of playing the first chord in turn, so the loop is closed on the best of them
        for (first in choices[0]) {
            var costs = mapOf(first to register(first))
            val back = mutableListOf<Map<List<Int>, List<Int>>>()
            for (next in choices.drop(1)) {
                val previous = costs
                val from = next.associateWith { v -> previous.keys.minBy { previous.getValue(it) + move(it, v) } }
                costs = next.associateWith { v -> previous.getValue(from.getValue(v)) + move(from.getValue(v), v) + register(v) }
                back += from
            }
            val last = costs.keys.minBy { costs.getValue(it) + move(it, first) }
            val total = costs.getValue(last) + move(last, first)
            if (best == null || total < best.first) {
                val path = mutableListOf(last)
                for (step in back.reversed()) path += step.getValue(path.last())
                best = total to path.reversed()
            }
        }
        val voicings = best!!.second
        val byIndex = played.map { it.index }.zip(voicings).toMap()
        return chords.indices.map { byIndex[it] }
    }

    /** Every close-position stack of [classes] whose lowest note is within an octave below [around]. */
    fun stacks(classes: List<Int>, around: Int): List<List<Int>> {
        val sorted = classes.sorted()
        return sorted.indices.flatMap { start ->
            val order = sorted.drop(start) + sorted.take(start)
            (around - 12 until around + 6).filter { Math.floorMod(it, 12) == order[0] }.map { low ->
                order.drop(1).fold(listOf(low)) { stack, pitchClass ->
                    stack + (stack.last() + 1 + Math.floorMod(pitchClass - stack.last() - 1, 12))
                }
            }
        }
    }

    /**
     * How far the voices move from [a] to [b]: voice by voice when both have as many, else each
     * note to the nearest of the other chord's, both ways.
     */
    fun move(a: List<Int>, b: List<Int>): Double =
        if (a.size == b.size) a.zip(b).sumOf { (x, y) -> abs(x - y) }.toDouble()
        else (b.sumOf { x -> a.minOf { abs(it - x) } } + a.sumOf { x -> b.minOf { abs(it - x) } }).toDouble()
}
