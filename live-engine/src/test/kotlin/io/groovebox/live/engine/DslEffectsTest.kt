package io.groovebox.live.engine

import io.groovebox.live.TrackBuilder
import io.groovebox.live.jam
import io.groovebox.live.fx.FXMap
import io.groovebox.live.fx.djf
import io.groovebox.live.fx.dist
import io.groovebox.live.fx.krush
import io.groovebox.live.fx.lpf
import io.groovebox.live.fx.waveDist
import io.groovebox.live.fx.chop
import io.groovebox.live.fx.hpf
import io.groovebox.live.fx.squiz
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.synth.ChannelFilter
import io.groovebox.synth.EffectParams
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * The effects the DSL's own builders make, as the engine takes them: a script written with the
 * DSL must not fail on an effect only because the two spell its params differently.
 */
class DslEffectsTest {
    private val note = sequenceOf(Synth(0.0, 1.0, "lead", TimeVarMidiNote(48)))

    @Test
    fun everyEffectTheEnginePlaysIsTakenAsTheDslWritesIt() {
        val onNotes = listOf(
            note.lpf(800), note.dist(0.4), note.krush(8, 4), note.djf(0.2), note.waveDist(0.3),
        ).map { it.single().fxs }
        val onTracks = trackFxs {
            reverb(level = 0.5, drywet = 0.6, damp = 0.4)
            delay(level = 0.5, echo = 0.75)
            djf(0.3)
        }

        for (fxs in onNotes + onTracks) checkAll(fxs)
    }

    @Test
    fun punktsEffectsWithNothingInTheBoxSaySoByName() {
        val onNotes = listOf(note.hpf(2000), note.squiz(2), note.chop(4)).map { it.single().fxs }
        val onTracks = trackFxs { comp(); chorus() }
        for (fxs in onNotes + onTracks) for ((name, fx) in fxs) {
            val failure = assertThrows<IllegalArgumentException> { EffectNames.check(name, fx.params.paramMap.keys) }
            assertTrue("\"$name\" is punkt's" in failure.message!!, failure.message)
        }
    }

    @Test
    fun theDjFilterSweepsALowPassOnItsLowerHalfAndLeavesTheUpperOpen() {
        val low = EffectNames.apply(EffectParams.DRY, "djf", mapOf("cutoff" to 0.25f), 120.0)
        assertEquals(ChannelFilter.TWO_POLE, low.filter())
        // halfway up the low half is halfway up 20 Hz to 10 kHz, as the ear hears it
        assertEquals(447f, low.filterCutoffHz(), 1f)

        val high = EffectNames.apply(EffectParams.DRY, "djf", mapOf("cutoff" to 0.8f), 120.0)
        assertEquals(ChannelFilter.OFF, high.filter())
    }

    @Test
    fun punktsKrushWrecksAsMuchAsTheWorseOfItsRateAndItsBits() {
        fun crush(vararg values: Pair<String, Float>) = EffectNames.apply(EffectParams.DRY, "krush", mapOf(*values), 120.0).crush()
        assertEquals(0f, crush("bits" to 16f, "crush" to 1f), 1e-6f)
        assertEquals(0.75f, crush("bits" to 16f, "crush" to 4f), 1e-6f)
        assertEquals(0.5f, crush("bits" to 8f, "crush" to 1f), 1e-6f)
    }

    private fun checkAll(fxs: FXMap) {
        assertTrue(fxs.isNotEmpty())
        for ((name, fx) in fxs) EffectNames.check(name, fx.params.paramMap.keys)
    }

    private fun trackFxs(body: TrackBuilder.() -> Unit) = jam { track("t", body) }.tracks.single().fxs
}
