package io.groovebox.studio.mixer

import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.jam
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FilterScaleTest {
    @Test
    fun aFilterIsToldByItsKindAndItsCutoff() {
        assertEquals("off", FilterScale.tells(FilterScale.OFF))
        assertEquals("LP 150 Hz", FilterScale.tells(0.0))
        assertEquals("LP 600 Hz", FilterScale.tells(FilterScale.SWITCHED_ON))
        assertEquals("LP 1.6 kHz", FilterScale.tells(0.25))
        assertEquals("HP 400 Hz", FilterScale.tells(0.75))
        assertEquals("HP 8.0 kHz", FilterScale.tells(1.0))
    }

    @Test
    fun theMiddleCatchesTheHandAndTheEndsHoldIt() {
        assertEquals(FilterScale.OFF, FilterScale.caught(0.49))
        assertEquals(FilterScale.OFF, FilterScale.caught(0.515))
        assertEquals(0.47, FilterScale.caught(0.47))
        assertEquals(0.0, FilterScale.caught(-0.2))
        assertEquals(1.0, FilterScale.caught(1.3))
    }

    @Test
    fun theEnginePagesSwitchAsksForTheFilterOnOrOff() {
        val engine = FakeLiveEngine()
        val asked = mutableListOf<Double>()
        val switch = EngineFilter(engine, asked::add)
        switch.toggle()
        engine.publish(jam { master { djf(0.8) } })
        assertEquals(0.8, switch.position())
        // off from wherever the hand has left it, a high-pass too
        switch.toggle()
        assertEquals(listOf(FilterScale.SWITCHED_ON, FilterScale.OFF), asked)
    }
}
