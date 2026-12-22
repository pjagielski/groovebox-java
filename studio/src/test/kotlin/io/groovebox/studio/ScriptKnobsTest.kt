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
    fun aKnobTurnsFromEndToEndAndWritesAsManyPlacesAsItReads() {
        val cutoff = knobs("track(\"a\") { + x.params(\"cutoff\" to 200) }").single().range
        assertEquals(0.0, cutoff.position(40.0))
        assertEquals(1.0, cutoff.position(20_000.0))
        assertEquals("849", cutoff.written(0.5), "half way is half the octaves")
        assertEquals("18000", cutoff.written(2.0))

        val gain = knobs("track(\"a\") { gain = 1 }").single().range
        assertEquals("0.50", gain.written(0.5))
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
