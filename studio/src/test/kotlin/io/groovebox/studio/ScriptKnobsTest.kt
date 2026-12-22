package io.groovebox.studio

import io.groovebox.live.engine.Knob
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScriptKnobsTest {
    @Test
    fun aNumberWrittenOutForAParamHasAKnob() {
        val text = """
            track("lead") {
                + line("0 1").synth("pluck", amp = 0.5).params("cutoff" to 829.8, "envAmount" to -1_200)
                gain = 0.45
                delay(level = 0.46, echo = 0.4)
                fx("duck", "depth" to 0.8, "millis" to 420)
            }
        """.trimIndent()
        val knobs = knobs(text)
        assertEquals(listOf(
            Knob.Param("cutoff") to "829.8", Knob.Param("envAmount") to "-1_200", Knob.Gain to "0.45",
            Knob.Effect("delay", "level") to "0.46", Knob.Effect("delay", "echo") to "0.4", Knob.Effect("duck", "depth") to "0.8",
        ), knobs.map { it.knob to text.substring(it.start, it.end) }, "the six that matter most, in the script's order")
        assertEquals(listOf<Number>(829.8, -1200, 0.45), knobs.take(3).map { it.value })
        assertTrue(knobs.all { it.track == "lead" })
    }

    @Test
    fun whatIsWorkedOutHasNone() {
        fun none(params: String) = assertEquals(emptyList<ScriptKnob>(), knobs("track(\"a\") {\n + x.params($params)\n}"), params)
        none("\"cutoff\" to 200 * 4")
        none("\"cutoff\" to 4 * 200")
        none("\"cutoff\" to lfo(200, 4000)")
        none("\"cutoff\" to open")
        none("// \"cutoff\" to 200")
        none("\"unknown\" to 200")
        // and a gain of a pattern is not the track's
        assertEquals(emptyList<ScriptKnob>(), knobs("track(\"a\") { + x.level(gain = 0.5) }"))
    }

    @Test
    fun ofAParamGivenTwiceTheFirstHasTheKnobAsItIsTheOnePlayed() {
        val text = "track(\"a\") {\n + x.params(\"cutoff\" to 200)\n + y.params(\"cutoff\" to 900)\n}"
        assertEquals(listOf<Number>(200), knobs(text).map { it.value })
    }

    @Test
    fun aKnobOfAnotherTrackIsNotThisOnes() {
        val text = "track(\"a\") { gain = 0.5 }\ntrack(\"b\") { gain = 0.7 }"
        assertEquals(listOf("a" to 0.5, "b" to 0.7), TrackSections.of(text).flatMap { section ->
            ScriptKnobs.of(text, KotlinHighlighter.spans(text), section).map { it.track to it.value }
        })
    }

    @Test
    fun theGainIsFoundThoughSixOtherKnobsComeBeforeIt() {
        val text = "track(\"a\") {\n gain = 0.5\n + x.params(\"cutoff\" to 200, \"resonance\" to 0.2, \"envAmount\" to 9, " +
            "\"detune\" to 3)\n reverb(mix = 0.2)\n delay(mix = 0.2)\n lpf(cutoff = 300, res = 0.1)\n}"
        val gain = TrackSections.of(text).firstNotNullOf { ScriptKnobs.gain(text, KotlinHighlighter.spans(text), it) }
        assertEquals("0.5", text.substring(gain.start, gain.end))
    }

    @Test
    fun aTrackWithNoGainHasRoomForOneAtTheTopOfItsBlock() {
        assertEquals("track(\"a\") {\n    gain = 1.0\n    + x\n}", givenGain("track(\"a\") {\n    + x\n}"))
        assertEquals("track(\"a\", muted = true) { // pads\n  gain = 1.0\n  + x\n}",
            givenGain("track(\"a\", muted = true) { // pads\n  + x\n}"))
        assertEquals("track(\"a\") { gain = 1.0; + x }", givenGain("track(\"a\") { + x }"))
        assertEquals("  track(\"a\") {\n      gain = 1.0\n  }", givenGain("  track(\"a\") {\n  }"))
        // the gain of a pattern is not the track's, nor is one commented out
        assertEquals("track(\"a\") { gain = 1.0; + x.level(gain = 0.5) }", givenGain("track(\"a\") { + x.level(gain = 0.5) }"))
        assertEquals("track(\"a\") {\n gain = 1.0\n // gain = 0.5\n}", givenGain("track(\"a\") {\n // gain = 0.5\n}"))
    }

    @Test
    fun aGainThatIsWorkedOutIsLeftAlone() {
        assertEquals(null, givenGain("track(\"a\") {\n gain = loud * 0.5\n + x\n}"))
        assertEquals(null, givenGain("track(\"a\") { gain = loud }"))
        assertEquals(null, givenGain("track(\"a\", muted = true)"), "and there is no block to write it in")
    }

    // the script once the gain is written where there is room for it, and it is a number to turn then
    private fun givenGain(text: String): String? {
        val section = TrackSections.of(text).single()
        val (at, line) = ScriptKnobs.roomForGain(text, KotlinHighlighter.spans(text), section) ?: return null
        val given = text.substring(0, at) + line + text.substring(at)
        val gain = ScriptKnobs.gain(given, KotlinHighlighter.spans(given), TrackSections.of(given).single())
        assertEquals(1.0, gain?.value, given)
        return given
    }

    @Test
    fun aKnobTurnsFromEndToEndAndWritesAsManyPlacesAsItReads() {
        val cutoff = knobs("track(\"a\") { + x.params(\"cutoff\" to 200) }").single().range
        assertEquals(0.0, cutoff.position(40.0))
        assertEquals(1.0, cutoff.position(20_000.0))
        assertEquals("849", cutoff.written(0.5), "half way is half the octaves")
        assertEquals("18000", cutoff.written(2.0))

        val gain = knobs("track(\"a\") { gain = 1 }").single().range
        assertEquals("1.99", gain.written(1.0), "as far as the fader on the pad goes")
        assertEquals(0.5, gain.position(0.995), 1e-9)
        val envelope = knobs("track(\"a\") { + x.params(\"envAmount\" to 0) }").single().range
        assertEquals("0", envelope.written(1.0 / 3 - 1e-9), "and nothing is not minus nothing")
        val wave = knobs("track(\"a\") { + x.params(\"wave\" to 1) }").single().range
        assertEquals("square", wave.read(1.0))
        assertEquals("1", wave.written(0.5))
    }

    @Test
    fun knobsStandBesideTheCodeWhileItsLinesLeaveThemRoom() {
        val short = List(12) { 40 }
        assertEquals(KnobPlan(3, 2, true, 0), KnobPlan.of(6, short, 900.0, 17.0, 8.0))
        assertEquals(KnobPlan(2, 3, true, 64), KnobPlan.of(6, short, 540.0, 17.0, 8.0))
        assertEquals(KnobPlan(5, 2, false, 184), KnobPlan.of(6, short, 480.0, 17.0, 8.0))
        // a line further down than the knobs may be as long as it likes
        assertTrue(KnobPlan.of(6, short + 200, 900.0, 17.0, 8.0).beside)
        assertFalse(KnobPlan.of(6, listOf(200) + short, 900.0, 17.0, 8.0).beside)
    }

    private fun knobs(text: String) = ScriptKnobs.of(text, KotlinHighlighter.spans(text), TrackSections.of(text).single())
}
