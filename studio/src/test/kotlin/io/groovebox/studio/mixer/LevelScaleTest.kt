package io.groovebox.studio.mixer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LevelScaleTest {
    @Test
    fun aGainIsWhereItsDecibelsAre() {
        assertEquals(0.0, LevelScale.position(0.0))
        assertEquals(0.0, LevelScale.position(0.001), "below the scale")
        assertEquals(1.0, LevelScale.position(4.0), "and above it")
        val half = LevelScale.position(1.0) - LevelScale.position(0.5)
        assertEquals(half, LevelScale.position(0.5) - LevelScale.position(0.25), 1e-9, "a half is as far wherever it is")
    }

    @Test
    fun whatTheHandleStandsForIsWrittenAsTheScriptHasIt() {
        for (gain in listOf("0.05", "0.28", "0.47", "1.00", "1.50")) {
            assertEquals(gain, LevelScale.written(LevelScale.position(gain.toDouble())))
        }
        assertEquals("0.00", LevelScale.written(0.0))
        assertEquals("1.99", LevelScale.written(1.0), "two places of what the engine takes, and not over it")
    }

    @Test
    fun decibelsAreToldToATenth() {
        assertEquals(listOf("0.0", "−6.0", "−∞"),
            listOf(LevelScale.decibels(1.0), LevelScale.decibels(0.5), LevelScale.decibels(0.0)))
        assertEquals("0.0", LevelScale.decibels(0.999), "and nothing is not minus nothing")
        assertTrue(LevelScale.decibels(1.99).startsWith("6."))
    }
}
