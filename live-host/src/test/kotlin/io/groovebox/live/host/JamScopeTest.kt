package io.groovebox.live.host

import io.groovebox.live.pattern.Sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JamScopeTest {
    @Test
    fun aTrackNameIsDeclaredOnce() {
        val scope = JamScope()
        scope.track("kick", listOf(Sample(0.0, 0.25, "bd")))

        val e = assertThrows<IllegalArgumentException> { scope.track("kick") {} }
        assertEquals("track \"kick\" is declared twice", e.message)
    }
}
