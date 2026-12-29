package io.groovebox.live.pattern

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DrumsTest {

    @Test
    fun aDrumVoiceIsASampleByItsName() {
        val pats = patterns(beats = 2) {
            + repeat(1).sample(kick)
            + repeat(1).sample(closedHat, at = 0.5, amp = 0.5)
            + repeat(2).sample("bd_haus")
        }

        assertEquals(
            listOf("kick", "bd_haus", "closedHat", "kick", "closedHat"),
            pats.map { (it as Sample).name })
        assertEquals(
            listOf(DrumVoice.KICK, null, DrumVoice.CLOSED_HAT, DrumVoice.KICK, DrumVoice.CLOSED_HAT),
            pats.map { (it as Sample).drum })
    }

    @Test
    fun everyVoiceIsFoundByItsName() {
        assertEquals(
            listOf(kick, snare, closedHat, openHat, clap, fatKick),
            listOf("kick", "snare", "closedHat", "openHat", "clap", "fatKick").map(DrumVoice::of))
        assertNull(DrumVoice.of("bd_haus"))
    }

    @Test
    fun theVoicesAreNamedAsTheEnginesDrums() {
        // io.groovebox.model.Drum in core; the bridge looks a voice up by its constant's name
        assertEquals(
            listOf("KICK", "SNARE", "CLOSED_HAT", "OPEN_HAT", "CLAP", "FAT_KICK"),
            DrumVoice.entries.map { it.name })
    }
}
