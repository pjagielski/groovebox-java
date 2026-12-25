package io.groovebox.studio.knobs

import io.groovebox.live.engine.Knob
import io.groovebox.live.engine.KnobTurn
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.TrackSections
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
        val six = List(6) { 1 }
        assertEquals(KnobPlan(3, true, 0, listOf(KnobGroup(6, 0.0))), KnobPlan.of(six, short, 900.0, 17.0, 8.0))
        assertEquals(KnobPlan(2, true, 64, listOf(KnobGroup(6, 0.0))), KnobPlan.of(six, short, 540.0, 17.0, 8.0))
        assertEquals(KnobPlan(5, false, 184, listOf(KnobGroup(6, 12.0))), KnobPlan.of(six, short, 480.0, 17.0, 8.0))
        // a line further down than the knobs may be as long as it likes
        assertTrue(KnobPlan.of(six, short + 200, 900.0, 17.0, 8.0).beside)
        assertFalse(KnobPlan.of(six, listOf(200) + short, 900.0, 17.0, 8.0).beside)
    }

    @Test
    fun knobsStandByTheLinesTheirNumbersAreOn() {
        // three params far down a track, as when all over them is commented out, and an effect further still
        val code = List(40) { 40 }
        assertEquals(listOf(KnobGroup(3, 24.0), KnobGroup(1, 32.0)), KnobPlan.of(listOf(25, 25, 25, 33), code, 900.0, 17.0, 8.0).groups)
        // what is on a line they are by already stands with them
        assertEquals(listOf(KnobGroup(4, 24.0)), KnobPlan.of(listOf(25, 25, 25, 28), code, 900.0, 17.0, 8.0).groups)
        // two groups never lie over one another, though the first grew longer than the lines between
        val rows = KnobPlan.of(listOf(10, 10, 10, 10, 21, 21), code, 900.0, 17.0, 8.0).groups
        assertEquals(listOf(4, 2), rows.map { it.count })
        assertTrue(rows[1].top * 17 >= rows[0].top * 17 + 2 * KnobNode.HEIGHT + 2 * KnobPlan.PADDING - 1e-6, "$rows")
    }

    @Test
    fun knobsByTheLastLinesMoveUpRatherThanHangOver() {
        val plan = KnobPlan.of(listOf(10, 10, 25, 38), List(40) { 40 }, 900.0, 17.0, 8.0)
        assertEquals(0, plan.room)
        assertEquals(listOf(2, 1, 1), plan.groups.map { it.count })
        assertEquals(40 * 17.0, plan.groups.last().top * 17 + KnobNode.HEIGHT + 2 * KnobPlan.PADDING, 1e-6)
        assertEquals(24.0, plan.groups[1].top, "and those over them stay")
    }

    @Test
    fun whereALongLineIsInTheWayTheTopOfTheCodeDoes() {
        val lines = List(40) { if (it == 26) 200 else 40 }
        assertEquals(KnobPlan(3, true, 0, listOf(KnobGroup(3, 0.0))), KnobPlan.of(listOf(25, 25, 25), lines, 900.0, 17.0, 8.0))
    }

    @Test
    fun theMasterHasAKnobToEachOfItsEffectsNamedOrNot() {
        val text = """
            master {
                djf(0.3)
                dub(amount = 0.2)
                crush(LFO(0.1, 0.4, 8))
                talkbox(0.25)
                scatter(chance = 0.1 + 0.2)
                stutter(4, at = 15)
            }
        """.trimIndent()
        val knobs = knobs(text)
        assertEquals(listOf(
            KnobTurn.FILTER to "0.3", Knob.Master("dub", "amount") to "0.2", Knob.Master("talkbox", "vowel") to "0.25",
            Knob.Master("stutter", "times") to "4", Knob.Master("stutter", "at") to "15",
        ), knobs.map { it.knob to text.substring(it.start, it.end) })
        assertEquals(listOf("LP 2.7 kHz", "0.20", "e", "4", "15"), knobs.map { it.range.read(it.value.toDouble()) })
        assertEquals("0.500", knobs.first().range.written(0.49), "the middle catches the hand")
        assertEquals(Knob.Effect("djf", "cutoff"), knobs("track(\"master\") { djf(cutoff = 0.3) }").single().knob, "a track is a track")
    }

    @Test
    fun aScriptWithNoFilterOverItsMixHasRoomForAnOpenOne() {
        assertEquals("x\n\nmaster {\n    djf(cutoff = 0.5)\n}\n", given("x"))
        assertEquals("x\n\nmaster {\n    djf(cutoff = 0.5)\n}\n", given("x\n"))
        assertEquals("master {\n    djf(cutoff = 0.5)\n  dub(0.2)\n}".replace("    djf", "  djf"), given("master {\n  dub(0.2)\n}"))
        assertEquals("master { djf(cutoff = 0.5); dub(0.2) }", given("master { dub(0.2) }"))
        assertEquals(null, given("master { djf(LFO(0.1, 0.5, 8)) }"), "it is worked out, so it is not the hand's")
        assertEquals("// master { djf(0.2) }\n\nmaster {\n    djf(cutoff = 0.5)\n}\n", given("// master { djf(0.2) }"))
        // and once it is there it is the pad's
        val text = given("track(\"a\") { djf(0.1) }")!!
        assertEquals(0.5, ScriptKnobs.filter(text, KotlinHighlighter.spans(text), TrackSections.of(text))!!.value)
    }

    private fun given(text: String): String? {
        val (at, code) = ScriptKnobs.roomForFilter(text, KotlinHighlighter.spans(text), TrackSections.of(text)) ?: return null
        return text.substring(0, at) + code + text.substring(at)
    }

    private fun knobs(text: String) = ScriptKnobs.of(text, KotlinHighlighter.spans(text), TrackSections.of(text).single())

    @Test
    fun aKnobTheScriptMakesStandsByItsLineInATrackAndOutsideThemAll() {
        val text = """
            bpm = 120
            val open = knob("open", 800, 200..4_000) // knob("no", 1, 0..2)
            val wet = knob(name = "wet mix", value = 0.3, range = 0.0..1.0)

            track("a") {
                + x.params("cutoff" to open, "resonance" to 0.2)
                gain = knob("loud", 0.5, 0.0..1.5)
            }
            val steps = knob("steps", 4, 1..8)
            val worked = knob("worked", 2 * 2, 1..8)
        """.trimIndent()
        val spans = KotlinHighlighter.spans(text)
        val sections = TrackSections.of(text)
        val loose = ScriptKnobs.loose(text, spans, sections)
        assertEquals(listOf(listOf("open" to "800", "wet mix" to "0.3"), listOf("steps" to "4")),
            loose.values.map { knobs -> knobs.map { it.title to text.substring(it.start, it.end) } })
        assertEquals(listOf(1..3, 8..9), loose.keys.map { it.first..it.last }, "up to the track, or to the end")
        assertEquals(listOf("resonance of a", "loud"), ScriptKnobs.of(text, spans, sections.single()).map { it.title })
        assertEquals(null, ScriptKnobs.gain(text, spans, sections.single()), "the fader leaves it to its knob")
    }

    @Test
    fun aKnobTurnsAsItsRangeIsWritten() {
        fun range(value: String, range: String) = "val a = knob(\"a\", $value, $range)".let { text ->
            ScriptKnobs.loose(text, KotlinHighlighter.spans(text), emptyList()).values.singleOrNull()?.single()?.range
        }
        assertEquals("894", range("800", "200..4000")?.written(0.5), "ten times over is heard in ratios")
        assertEquals("0.50", range("0.2", "0.0..1.0")?.written(0.5))
        assertEquals("0.50", range("0.2", "0..1")?.written(0.5), "a number between whole ends is not a whole one")
        assertEquals("0.0", range("3.0", "-12.0..12.0")?.written(0.5))
        assertEquals("0.050", range("0.02", "0.0..0.1")?.written(0.5))
        assertEquals(true, range("4", "1..8")?.steps)
        assertEquals(null, range("4", "8..1"))
    }
}
