package io.groovebox.studio

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FX
import io.groovebox.live.fx.FXMap
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MixerRowTest {
    @Test
    fun aRowTellsTheGainWhatPlaysTheTrackAndItsEffectsOnce() {
        val delayed = FXMap(mapOf("delay" to FX("delay")))
        val jam = LiveJam(120.0, 4.0, listOf(
            LiveTrack("drums", listOf(Sample(0.0, 1.0, "kick"), Sample(1.0, 1.0, "kick"), Sample(2.0, 1.0, "clap"))),
            LiveTrack("lead", listOf(Synth(0.0, 1.0, "pluck", TimeVarMidiNote(60), fxs = delayed)), gain = 0.5f,
                fxs = FXMap(mapOf("reverb" to FX("reverb"), "delay" to FX("delay")))),
            LiveTrack("empty", emptyList(), gain = 0f),
        ))

        assertEquals(listOf(
            MixerRow("drums", "0.0 dB", "kick, clap", "–"),
            MixerRow("lead", "-6.0 dB", "pluck", "reverb, delay"),
            MixerRow("empty", "−∞ dB", "–", "–"),
        ), MixerRow.of(jam))
    }

    @Test
    fun aGainAHairUnderOneIsNotMinusNothing() {
        assertEquals("0.0 dB", MixerRow.decibels(0.999f))
        assertEquals("-10.0 dB", MixerRow.decibels(0.3162f))
    }
}
