package io.groovebox.live

import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LiveJamTest {
    @Test
    fun aSynthNoteKeepsItsParamsAndEffectsWhenOneIsAdded() {
        val note = Synth(0.0, 1.0, "lead", TimeVarMidiNote(60, 63))
            .addParamsN("cutoff" to 1200)
            .addFxN("lpf", "cutoff" to 800)
            .addFxN("lpf", "res" to 0.3)

        assertEquals(listOf("cutoff" to 1200f), note.params.compute(0.0))
        assertEquals(setOf("cutoff", "res"), note.fxs.getValue("lpf").params.keys)
        assertEquals(63, note.midinote.compute(1))
    }

    @Test
    fun aJamWithNoLengthIsRefused() {
        assertThrows<IllegalArgumentException> { LiveJam(120.0, 0.0, emptyList()) }
    }
}
