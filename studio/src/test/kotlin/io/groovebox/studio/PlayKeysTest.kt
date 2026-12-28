package io.groovebox.studio

import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayKeysTest {
    @Test
    fun aDotWithControlPlaysAndStopsAnywhere() {
        // the shortcut key is Command on a Mac
        val dot = pressed(KeyCode.PERIOD, control = !MAC, meta = MAC)
        assertTrue(Studio.playsOrStops(dot, inCode = true))
        assertTrue(Studio.playsOrStops(dot, inCode = false))
        assertFalse(Studio.playsOrStops(pressed(KeyCode.PERIOD), inCode = true), "a dot alone is typed")
    }

    @Test
    fun spacePlaysAndStopsButWhereItIsTyped() {
        assertTrue(Studio.playsOrStops(pressed(KeyCode.SPACE), inCode = false))
        assertFalse(Studio.playsOrStops(pressed(KeyCode.SPACE), inCode = true))
        assertFalse(Studio.playsOrStops(pressed(KeyCode.SPACE, control = true), inCode = false), "that is another key")
    }

    private fun pressed(code: KeyCode, control: Boolean = false, meta: Boolean = false) =
        KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, control, false, meta)

    private companion object {
        val MAC = System.getProperty("os.name").startsWith("Mac")
    }
}
