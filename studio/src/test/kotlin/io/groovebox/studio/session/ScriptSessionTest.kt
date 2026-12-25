package io.groovebox.studio.session

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.ScriptHost
import io.groovebox.live.host.Timings
import io.groovebox.studio.knobs.ScriptKnob
import io.groovebox.studio.knobs.ScriptKnobs
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.TextTrail
import io.groovebox.studio.script.TrackSections
import java.util.concurrent.CompletableFuture
import javax.sound.sampled.LineUnavailableException
import kotlin.time.Duration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScriptSessionTest {
    private val fake = FakeLiveEngine()
    private val host = SlowHost()
    private val script = Typed("track(\"bass\") {\n    gain = 0.5\n}\n")
    private val told = mutableListOf<String>()
    private val session = session(fake)

    private fun session(engine: LiveEngine) = ScriptSession(engine, host, script, Told(), Runnable::run)

    @Test
    fun aScriptIsPlayedOnceItsAnswerComes() {
        session.evaluate(takeNow = false)
        assertEquals(listOf("evaluating"), told)
        assertTrue(fake.published.isEmpty())
        host.answer()
        assertEquals(listOf("evaluating", "played"), told)
        assertEquals(session.newest, fake.published.single())
        assertEquals(0, fake.takenNow)
        session.evaluate(takeNow = true)
        host.answer()
        assertEquals("played now", told.last())
        assertEquals(1, fake.takenNow)
    }

    @Test
    fun anAnswerThatComesLateIsNotTakenForTheNewest() {
        session.evaluate(takeNow = false)
        script.text = script.text.replace("0.5", "0.7")
        session.evaluate(takeNow = false)
        host.answer(1)
        host.answer(0)
        assertEquals(listOf(0.7f), gains(fake.published))
        assertEquals(1, told.count { it == "played" })
    }

    @Test
    fun aJamTheEngineRefusesLeavesTheOldOne() {
        play()
        val old = session.newest
        val session = session(object : LiveEngine by fake {
            override fun publish(jam: LiveJam) = throw IllegalArgumentException("Unknown synth")
        })
        session.evaluate(takeNow = true)
        host.answer()
        assertEquals("wrong: Unknown synth", told.last())
        assertEquals(old, fake.published.single())
        assertEquals(0, fake.takenNow)
    }

    @Test
    fun aKnobTurnedIsWrittenAndPlayedAtOnceAndSettledWhenItHasRested() {
        play()
        told.clear()
        turnGain("0.80")
        assertTrue("gain = 0.80" in script.text)
        assertEquals(listOf(0.8f), gains(fake.published), "the jam it has is turned, and no other sent")
        session.release(script.gain("bass"))
        rest()
        assertEquals(1, script.turnsEnded)
        host.answer()
        assertEquals(listOf("settled at 0.8"), told)
        assertEquals(1, fake.published.size)
    }

    @Test
    fun aKnobTurnedWhileTheCompilerWorksIsInTheJamItMakes() {
        session.evaluate(takeNow = false)
        turnGain("0.80")
        host.answer()
        assertEquals(listOf(0.8f), gains(fake.published))
    }

    @Test
    fun aKnobAtRestDoesNotSendWhatElseWasTyped() {
        play()
        script.text += "// more"
        turnGain("0.80")
        session.release(script.gain("bass"))
        rest()
        assertEquals(1, host.asked.size)
    }

    @Test
    fun aKnobLetGoOfJustBeforeDoesNotTakeThePlaceOfTakeNow() {
        play()
        turnGain("0.80")
        session.release(script.gain("bass"))
        session.evaluate(takeNow = true)
        rest()
        host.answer()
        assertEquals(1, fake.takenNow)
        assertEquals("played now", told.last())
    }

    @Test
    fun aTrackWithNoGainIsGivenOneToTurn() {
        script.text = "track(\"bass\") {\n    mute()\n}\n"
        play()
        turnGain("0.80")
        assertEquals("track(\"bass\") {\n    gain = 0.80\n    mute()\n}\n", script.text)
        assertEquals(listOf(0.8f), gains(fake.published))
    }

    @Test
    fun aDeviceThatCannotBeOpenedIsTold() {
        session(object : LiveEngine by fake {
            override fun play() = throw LineUnavailableException("line in use")
        }).playOrStop()
        assertEquals(listOf("failed: Cannot play: line in use"), told)
    }

    @Test
    fun whatFailsOnEveryBeatIsToldOnceUntilTheScriptIsSentAgain() {
        val session = session(object : LiveEngine by fake {
            override val failure = IllegalStateException("boom")
        })
        repeat(3) { session.tick(it.toLong()) }
        assertEquals(listOf("failed: A param failed as the jam played, and its knob stays where it was: boom"), told)
        session.evaluate(takeNow = false)
        session.tick(4)
        assertEquals(3, told.size)
    }

    private fun play() {
        session.evaluate(takeNow = false)
        host.answer()
        session.playOrStop()
    }

    private fun turnGain(written: String) = session.turnGain("bass", written)

    // frames enough for a knob let go of to settle
    private fun rest() = (1L..3L).forEach { session.tick(it * 1_000_000_000) }

    private fun gains(jams: List<LiveJam>) = jams.map { it.tracks.single().gain }

    private inner class Told : SessionView {
        override fun evaluating() {
            told += "evaluating"
        }

        override fun evaluated(result: Evaluation, takenNow: Boolean) {
            told += if (result is Evaluation.Failure) "wrong: ${result.diagnostics.single().message}" else if (takenNow) "played now" else "played"
        }

        override fun settled(knob: ScriptKnob) {
            told += "settled at ${knob.value}"
        }

        override fun redrawn(jam: LiveJam) {
            told += "redrawn"
        }

        override fun failed(what: String) {
            told += "failed: $what"
        }
    }

    /** Answers when it is told to, with a track as loud as the script's gain says. */
    private class SlowHost : ScriptHost {
        val asked = mutableListOf<Pair<String, CompletableFuture<Evaluation>>>()

        override fun evaluate(source: String) = CompletableFuture<Evaluation>().also { asked += source to it }

        fun answer(request: Int = asked.lastIndex) {
            val (source, future) = asked[request]
            val gain = Regex("""gain = ([\d.]+)""").find(source)?.groupValues?.get(1)?.toFloat() ?: 1f
            future.complete(Evaluation.Success(LiveJam(120.0, 4.0, listOf(LiveTrack("bass", emptyList(), gain = gain))), Timings(Duration.ZERO, Duration.ZERO)))
        }
    }

    /** A script with no editor around it. */
    private class Typed(override var text: String) : OpenScript {
        var turnsEnded = 0

        private val spans get() = KotlinHighlighter.spans(text)
        private val sections get() = TrackSections.of(text, spans)

        override fun trail() = TextTrail()

        override fun write(knob: ScriptKnob, number: String) {
            text = text.replaceRange(knob.start, knob.end, number)
        }

        override fun gain(track: String, add: Boolean): ScriptKnob? {
            val section = sections.firstOrNull { it.name == track } ?: return null
            if (add) ScriptKnobs.roomForGain(text, spans, section)?.takeIf { ScriptKnobs.gain(text, spans, section) == null }
                ?.let { (at, line) -> text = text.replaceRange(at, at, line) }
            return ScriptKnobs.gain(text, spans, sections.first { it.name == track })
        }

        override fun filter(add: Boolean): ScriptKnob? = ScriptKnobs.filter(text, spans, sections)

        override fun now(knob: ScriptKnob) = gain(knob.track, add = false) ?: knob

        override fun endOfTurn() {
            turnsEnded++
        }
    }
}
