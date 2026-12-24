package io.groovebox.studio

import io.groovebox.live.engine.FakeLiveEngine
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
    fun theEnginePagesSwitchTurnsThePadsFilterOnAndOff() {
        val engine = FakeLiveEngine()
        val switch = EngineFilter(engine)
        switch.toggle()
        assertEquals(FilterScale.SWITCHED_ON, engine.filter)
        // off from wherever the hand has left it, a high-pass too
        engine.filter = 0.8
        assertEquals(0.8, switch.position())
        switch.toggle()
        assertEquals(FilterScale.OFF, engine.filter)
    }
}
