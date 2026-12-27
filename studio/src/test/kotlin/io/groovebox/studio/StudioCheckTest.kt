package io.groovebox.studio

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The check a package is started with must tell a studio that works from one that does not. */
class StudioCheckTest {
    @Test
    fun theExamplesAreWithoutFault() = assertEquals(emptyList<String>(), StudioCheck.examples())

    @Test
    fun aScriptThatDoesNotCompileIsAFault() {
        val faults = StudioCheck.faults(mapOf("good" to "bpm = 120", "bad" to "bpm = nothing"))

        assertEquals(1, faults.size, "$faults")
        assertTrue(faults.single().startsWith("bad: ") && "nothing" in faults.single(), "$faults")
    }
}
