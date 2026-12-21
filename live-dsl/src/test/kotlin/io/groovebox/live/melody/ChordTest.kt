package io.groovebox.live.melody

import io.groovebox.live.melody.Intervals.major
import io.groovebox.live.melody.Intervals.minor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChordTest {

    @Test
    fun shouldCreateChords() {
        val Fmin = Scale(F, minor)
        val Abmaj = Scale(A.flat(), major)
        val Amin = Scale(A, minor)
        val Bbmin = Scale(B.flat(), minor)
        val Cmin = Scale(C, minor)

        val chord = Abmaj.chord(Chord.I)
        assertEquals(chord, Fmin.chord(Chord.III))
        assertEquals(Bbmin.chord(Chord.I), Fmin.chord(Chord.IV))
        assertEquals(Cmin.chord(Chord.I.high()), Fmin.chord(Chord.V))
        assertEquals(listOf(B, E.high(), A.high()), Amin.chord(Chord(4, listOf(0, 3, 4)).inversion(2).low()))
    }

    @Test
    fun seventhsAndNinthsStackOnTheTriad() {
        assertEquals(listOf(0, 2, 4, 6), Chord.I.seventh().degrees())
        assertEquals(listOf(3, 5, 7, 9, 11), Chord.IV.ninth().degrees())
        assertEquals(listOf(4, 7, 8), Chord.V.sus4().degrees())
    }
}
