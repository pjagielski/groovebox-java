package io.groovebox.studio.editor

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CodeFlashTest {
    @Test
    fun linesThatTouchAreOneLightAndABandIsItsOwn() {
        val rows = listOf(Lit(34.0, 17.0), Lit(0.0, 17.0), Lit(17.2, 17.0), Lit(51.0, 46.0, band = true), Lit(120.0, 17.0))
        assertEquals(listOf(Lit(0.0, 51.0), Lit(51.0, 46.0, band = true), Lit(120.0, 17.0)), CodeFlash.joined(rows))
    }
}
