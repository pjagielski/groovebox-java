package io.groovebox.live.pattern

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class FigureTest {
    @Test
    fun aFigureSaysItsValuesAsOftenAsItIsToldAndThenTheNext() {
        assertEquals(
            listOf(1.5, 6.0, 1.5, 6.0, 2.5, 0.75, 0.5, 0.75, 0.5),
            2.of(1.5, 6.0).then(2.5).then(2.of(0.75, 0.5)).toList(),
        )
        // one value is still that value so many times, and not a product
        assertEquals(listOf(0.5, 0.5, 0.5), 3.of(0.5).toList())
        assertThrows(IllegalArgumentException::class.java) { 0.of(1) }
    }

    @Test
    fun aFigureEndsAndACycleOfItDoesNot() {
        assertEquals(listOf(0.0, 1.0, 2.0), 2.of(1).then(2).phrase().map { it.beat }.toList())
        assertEquals(listOf(0, 0, 2, 0, 0, 2, 0), cycle(2.of(0).then(2)).take(7).toList())
    }
}
