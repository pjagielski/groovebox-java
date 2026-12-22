package io.groovebox.live.source

/**
 * A stretch of a script, [start] inclusive and [end] exclusive, that something played is written
 * at. A [line] is the whole statement's rather than a word's: all that is known of a note worked
 * out in plain Kotlin, and drawn quieter than the word of a pattern.
 */
data class Place(val start: Int, val end: Int, val line: Boolean = false)

/**
 * The places in a script a note comes from: the word of the pattern that says when it plays, the
 * chord it is a note of, the level it was given. An editor lights them up while the note sounds.
 *
 * Any two are equal: where a note is written is no part of what it is, so notes compare by what
 * is heard, whether a script made them or a test wrote them by hand.
 */
class Written(val places: List<Place>) {
    operator fun plus(place: Place?) = if (place == null || place in places) this else Written(places + place)

    operator fun plus(other: Written) = if (places.isEmpty()) other else other.places.fold(this) { all, place -> all + place }

    override fun equals(other: Any?) = other is Written
    override fun hashCode() = 0
    override fun toString() = places.toString()

    companion object {
        /** What a note made outside a script is written at. */
        val NOWHERE = Written(emptyList())

        /** The word [at] in a string whose text begins at [literal], or nowhere if that is not known. */
        fun word(literal: Int?, at: Int, length: Int): Written =
            if (literal == null) NOWHERE else Written(listOf(Place(literal + at, literal + at + length)))
    }
}
