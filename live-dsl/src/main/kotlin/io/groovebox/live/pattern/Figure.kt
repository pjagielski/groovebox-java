package io.groovebox.live.pattern

import io.groovebox.live.source.ScriptSource
import io.groovebox.live.source.Written

/**
 * A few values in a row, some of them said more than once: `3.of(1.5, 6.0, 0.5).then(1.5, 2.5)` is
 * eleven durations. It ends, unlike [cycle], so that another can follow it, and `cycle(figure)`
 * plays it over and over.
 */
class Figure<out T> internal constructor(internal val values: List<Pair<T, Written>>) : Sequence<T> {
    override fun iterator() = values.asSequence().map { it.first }.iterator()
}

/**
 * The values [xs] this many times over. It is not called `times`, as Kotlin would take `3.times(0.5)`
 * for a multiplication and give a single 1.5.
 */
fun <T : Any> Int.of(vararg xs: T): Figure<T> {
    require(this > 0) { "A figure is played once at least, not $this times" }
    val once = writtenIn("of", xs.toList())
    return Figure(List(this) { once }.flatten())
}

/** This figure and then the values [xs]. */
fun <T : Any> Figure<T>.then(vararg xs: T): Figure<T> = Figure(values + writtenIn("then", xs.toList()))

/** This figure and then [next]. */
fun <T : Any> Figure<T>.then(next: Figure<T>): Figure<T> = Figure(values + next.values)

/** The values of [figure] over and over, without end. */
fun <T : Any> cycle(figure: Figure<T>): Sequence<T> = WrittenSequence(endlessly(figure.values))

// the values with where the call of [function] the script is making writes them, if it does
private fun <T : Any> writtenIn(function: String, xs: List<T>): List<Pair<T, Written>> =
    xs.zip(ScriptSource.current()?.arguments(function, xs) ?: xs.map { Written.NOWHERE })
