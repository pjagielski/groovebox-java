package io.groovebox.live.engine

import io.groovebox.live.LiveJam
import io.groovebox.live.jam
import io.groovebox.live.param.Computable
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.sample
import io.groovebox.live.pattern.params
import io.groovebox.live.pattern.fx
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KnobTurnTest {
    private val lead = sequenceOf(Synth(0.0, 1.0, "lead", TimeVarMidiNote(57)), Synth(2.0, 1.0, "lead", TimeVarMidiNote(60)))

    @Test
    fun aTurnMakesTheJamTheScriptWouldWithTheNumberChanged() {
        val before = made(cutoff = 800, mix = 0.4, gain = 0.5)
        assertEquals(made(cutoff = 1200, mix = 0.4, gain = 0.5), KnobTurn("lead", Knob.Param("cutoff"), 800, 1200).on(before))
        assertEquals(made(cutoff = 800, mix = 0.7, gain = 0.5), KnobTurn("lead", Knob.Effect("delay", "mix"), 0.4, 0.7).on(before))
        assertEquals(made(cutoff = 800, mix = 0.4, gain = 0.9), KnobTurn("lead", Knob.Gain, 0.5, 0.9).on(before))
    }

    @Test
    fun anotherNumberAnotherTrackAndAParamWorkedOutStayAsTheyAre() {
        val before = made(cutoff = 800, mix = 0.4, gain = 0.5)
        assertEquals(before, KnobTurn("lead", Knob.Param("cutoff"), 900, 1200).on(before))
        assertEquals(before, KnobTurn("bass", Knob.Param("cutoff"), 800, 1200).on(before))
        assertEquals(before, KnobTurn("lead", Knob.Gain, 0.6, 1.0).on(before))
        val swept = jam(beats = 4) { track("lead") { + lead.params("cutoff" to Computable { it * 100 }) } }
        assertEquals(swept, KnobTurn("lead", Knob.Param("cutoff"), 100, 200).on(swept))
    }

    private fun made(cutoff: Number, mix: Number, gain: Number): LiveJam = jam(beats = 4) {
        track("drums") { + repeat(1).sample(kick) }
        track("lead") {
            + lead.params("cutoff" to cutoff, "resonance" to 0.5)
            fx("delay", "mix" to mix)
            this.gain = gain
        }
    }
}
