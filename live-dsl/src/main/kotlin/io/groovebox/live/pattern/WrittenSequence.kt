package io.groovebox.live.pattern

import io.groovebox.live.source.ScriptRun
import io.groovebox.live.source.ScriptSource
import io.groovebox.live.source.Written

/**
 * Values that know where the script writes them, as the `1` of `repeat(1)`. To a script it is a
 * sequence like any other; what makes notes of the values asks for the places with [placed].
 */
internal class WrittenSequence<out T>(val placed: Sequence<Pair<T, Written>>) : Sequence<T> {
    override fun iterator() = placed.map { it.first }.iterator()
}

/** The values with where they are written, which is nowhere once plain Kotlin has worked on them. */
internal fun <T> Sequence<T>.placed(): Sequence<Pair<T, Written>> = when (this) {
    is WrittenSequence<T> -> placed
    is Figure<T> -> values.asSequence()
    else -> map { it to Written.NOWHERE }
}

/** The values through [func], each still written where it was. */
internal fun <T, R> Sequence<T>.mapPlaced(func: (T) -> R): Sequence<R> =
    WrittenSequence(placed().map { (value, written) -> func(value) to written })

/**
 * The sequence [make] makes, made anew each time it is gone through. What a pattern counts as it
 * goes, such as the beat it has got to, belongs in there: a pattern kept in a `val` and played on
 * two tracks would otherwise go on in the second from where the first one ended.
 */
internal fun <T> fromTheTop(make: () -> Sequence<T>): Sequence<T> = Sequence { make().iterator() }

/** The [values] over and over, written in the call of [function] the script is now making. */
internal fun <T : Any> writtenOver(function: String, values: List<T>): Sequence<T> {
    val places = ScriptSource.current()?.arguments(function, values) ?: return endlessly(values)
    return WrittenSequence(endlessly(values.zip(places)))
}

/** The [values] over and over; the DSL's own work asks here, as no script wrote it. */
internal fun <T : Any> endlessly(values: List<T>): Sequence<T> = fromTheTop {
    var i = 0
    generateSequence {
        ScriptRun.check()
        values[i++ % values.size]
    }
}

/** 0, 1, 2 and on without end, as the bars of a pattern that comes round are counted. */
internal fun counting(): Sequence<Int> = generateSequence(0) {
    ScriptRun.check()
    it + 1
}
