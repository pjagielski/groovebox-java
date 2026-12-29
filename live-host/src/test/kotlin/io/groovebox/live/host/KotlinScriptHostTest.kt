package io.groovebox.live.host

import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FX
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Compiles real scripts, which takes seconds for the first and a few hundred milliseconds after,
 * so the whole class shares one host, as the studio does.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KotlinScriptHostTest {
    private val host = KotlinScriptHost()

    @AfterAll
    fun close() = host.close()

    private fun evaluate(source: String) = host.evaluate(source.trimIndent()).get(60, TimeUnit.SECONDS)

    @Test
    fun aScriptIsTheBodyOfAJamItsLooseNotesFindingTracksAndItsLengthSetLast() {
        val result = evaluate("""
            + repeat(1).sample(kick)
            + repeat(2).phrase().synth("tb303")
            track("pad") {
                + repeat(4).phrase().synth("lead")
                reverb(level = 0.5, drywet = 0.5, damp = 0.5)
            }
            beats = 8
        """)

        val jam = assertInstanceOf(Evaluation.Success::class.java, result).jam
        assertEquals(listOf("pad", "drums", "tb303"), jam.tracks.map { it.name })
        // every track is cut to the length the script set at its end, not the one it began with
        assertEquals(listOf(2, 8, 4), jam.tracks.map { it.notes.size })
    }

    @Test
    fun aScriptMakesKnobsOfItsOwnAndReckonsWithThem() {
        val result = evaluate("""
            val open = knob("open", 800, 200..4000)
            val wet = knob("wet", 0.3, 0.0..1.0)
            track("bass") {
                + repeat(1).phrase().synth("tb303").params("cutoff" to open * 2, "resonance" to 0.5).lpf(open)
                gain = 1 - wet
                reverb(level = wet, drywet = 1, damp = 0.5)
            }
            beats = 4
        """)

        val jam = assertInstanceOf(Evaluation.Success::class.java, result).jam
        val bass = jam.tracks.single()
        assertEquals(0.7f, bass.gain)
        assertEquals(1600.0, ((bass.notes.first() as Synth).params["cutoff"] as Value.Fixed).value.toDouble())
        assertEquals(setOf("open", "wet"), jam.knobs().map { it.name }.toSet())
    }

    @Test
    fun aTrackBlockCannotReachTheJamAroundIt() {
        val result = evaluate("""
            track("a") {
                track("b") { }
            }
        """)

        assertInstanceOf(Evaluation.Failure::class.java, result)
    }

    @Test
    fun aScriptMakesTheJamItDeclares() {
        val result = evaluate("""
            bpm = 124
            beats = 8
            track("bass") {
                gain = 0.8
                fx("lpf", "cutoff" to 800)
                +Synth(0.0, 1.0, "lead", TimeVarMidiNote(36))
            }
            track("drums", (0 until 8).map { Sample(it.toDouble(), 0.25, "bd") })
        """)

        val success = assertInstanceOf(Evaluation.Success::class.java, result)
        val jam = success.jam
        assertEquals(124.0, jam.bpm)
        assertEquals(8.0, jam.lengthBeats)
        assertEquals(listOf("bass", "drums"), jam.tracks.map { it.name })
        assertEquals(
            LiveTrack(
                "bass", listOf(Synth(0.0, 1.0, "lead", TimeVarMidiNote(36))), gain = 0.8f,
                fxs = io.groovebox.live.fx.FXMap("lpf" to FX("lpf", "cutoff" to Value.Fixed(800))),
            ),
            jam.tracks[0],
        )
        assertEquals(8, jam.tracks[1].notes.size)
        assertTrue(success.timings.compile > Duration.ZERO, "compile time ${success.timings}")
        println("warm-up ${host.warmedUp.get()}, then ${success.timings}")
    }

    @Test
    fun aScriptReachesTheDslBuildersWithNoImports() {
        // the melody package and the intervals by name are imported by default, as in punkt
        val result = evaluate("""
            track("bass", patterns(beats = 8) {
                + Scale(C.sharp(), minor).low()
                    .phrase(degrees(listOf(0, -4, -2, -1)), cycle(0.75, 0.75, 0.5))
                    .synth("tr808")
            })
        """)

        val success = assertInstanceOf(Evaluation.Success::class.java, result)
        assertEquals(49, success.jam.tracks.single().notes.first().midinote!!.compute(0))
    }

    @Test
    fun aCompileErrorIsWhereItIs() {
        val result = evaluate("""
            bpm = 120
            track("bass") {
                +Synth(0.0, 1.0, "lead", nope)
            }
        """)

        val failure = assertInstanceOf(Evaluation.Failure::class.java, result)
        val error = failure.diagnostics.single { it.severity == Diagnostic.Severity.ERROR }
        assertTrue("nope" in error.message, error.message)
        assertEquals(listOf(3, 30, 3, 34), listOf(error.line, error.column, error.endLine, error.endColumn))
    }

    @Test
    fun aWarningDoesNotStopTheScript() {
        val result = evaluate("""
            val unused = 1 as Int
            track("kick", listOf(Sample(0.0, 0.25, "bd")))
        """)

        val success = assertInstanceOf(Evaluation.Success::class.java, result)
        val warning = success.warnings.single()
        assertEquals(Diagnostic.Severity.WARNING, warning.severity)
        assertEquals(1, warning.line)
    }

    @Test
    fun aScriptThatThrowsFailsOnTheLineItThrewFrom() {
        val result = evaluate("""
            track("kick", listOf(Sample(0.0, 0.25, "bd")))
            track("hats") {
                error("no hats today")
            }
        """)

        val failure = assertInstanceOf(Evaluation.Failure::class.java, result)
        val error = failure.diagnostics.single()
        assertTrue("no hats today" in error.message, error.message)
        assertEquals(listOf(3, 1, 3, 27), listOf(error.line, error.column, error.endLine, error.endColumn))
    }

    /** [source] fails on [line] as a script that does not end, and the one after it plays. */
    private fun assertStopped(lines: IntRange, source: String, why: String = "was stopped", left: Int = 0) {
        val failure = assertInstanceOf(Evaluation.Failure::class.java, evaluate(source))
        val error = failure.diagnostics.single { it.severity == Diagnostic.Severity.ERROR }
        assertTrue(why in error.message, error.message)
        assertTrue(error.line in lines, "on ${error.line}, not $lines")
        // stopped, that is, and not only let go of
        assertEquals(left, leftRunning().size, "scripts still running")
        assertInstanceOf(Evaluation.Success::class.java, evaluate("bpm = 99"))
    }

    @Test
    fun aLoopWithNoEndIsStoppedOnItsLineAndTheNextScriptPlays() = assertStopped(3..3, """
        track("kick") {
            var i = 0
            while (true) i++
        }
    """, why = "still running after 2s")

    @Test
    fun aLoopThatCatchesEveryExceptionIsStoppedAllTheSame() {
        // it is on any line of the loop when it is told
        assertStopped(1..5, """
            while (true) {
                try {
                    listOf(1).first { it > 1 }
                } catch (e: Exception) { }
            }
        """)
    }

    @Test
    fun aSequenceTheScriptMakesWithNoEndIsStoppedBeforeItFillsTheMemory() = assertStopped(1..2, """
        val count = generateSequence(1) { it + 1 }
        val all = count.toList()
    """, why = "had made 256 MB")

    @Test
    fun anEndlessPatternTakenWholeIsStopped() = assertStopped(2..2, """
        val hats = cycle(0.25, 0.5)
        track("hats", hats.toList().asSequence().sample("hh").toList())
    """, why = "had made 256 MB")

    @Test
    fun aPatternThatNeverComesToANoteIsStoppedWhereItIsAdded() = assertStopped(3..3, """
        track("hats") {
            + repeat(1).sample(kick)
            + repeat(1).phrase().every(1, Step::rest).sample("hh")
        }
    """)

    @Test
    fun aScriptThatWaitsIsWokenAndStopped() = assertStopped(1..1, """
        Thread.sleep(60_000)
    """)

    @Test
    fun stepsOfNoLengthFailAtOnceWhereTheyAreAdded() {
        val failure = assertInstanceOf(Evaluation.Failure::class.java, evaluate("""
            track("hats") {
                + repeat(0).sample("hh")
            }
        """))

        val error = failure.diagnostics.single()
        assertTrue("do its steps have a length?" in error.message, error.message)
        assertEquals(2, error.line)
        assertTrue(failure.timings!!.run < 1.seconds, "before the limit: ${failure.timings}")
    }

    @Test
    fun aScriptThatCannotBeStoppedIsLetGoOfAndTheNextPlays() {
        // a loop of the test's own stands in for a library's: nothing in it asks whether to stop
        Stubborn.go = true
        try {
            assertStopped(1..1, "io.groovebox.live.host.Stubborn.run()", left = 1)
        } finally {
            Stubborn.go = false
            leftRunning().forEach { it.join(5_000) }
        }
    }

    @Test
    fun aComputedParamThatNeverEndsIsStoppedOnItsLine() {
        for (where in listOf("djf(endless)", "+ repeat(1).phrase().synth(\"sub\").params(\"cutoff\" to endless)")) assertStopped(1..4, """
            val endless = io.groovebox.live.param.Computable { beat ->
                var x = beat
                while (x >= 0) x += 1
                x
            }
            track("bass") { + repeat(1).phrase().synth("sub") }
            ${if (where.startsWith("djf")) "master { $where }" else "track(\"lead\") { $where }"}
        """)
    }

    @Test
    fun aComputedParamThatThrowsFailsOnItsLine() {
        val result = evaluate("""
            track("bass") {
                + repeat(1).phrase().synth("sub")
                    .lpf(io.groovebox.live.param.Computable { listOf(1)[5] })
            }
        """)

        val error = assertInstanceOf(Evaluation.Failure::class.java, result).diagnostics.single()
        assertTrue("OutOfBounds" in error.message, error.message)
        assertEquals(3, error.line)
    }

    private fun leftRunning() = Thread.getAllStackTraces().keys.filter { it.isAlive && it.name == "live-script-run" }

    @Test
    fun aJamThatCannotBeIsAFailure() {
        val result = evaluate("""
            bpm = 0
        """)

        val failure = assertInstanceOf(Evaluation.Failure::class.java, result)
        assertTrue("bpm must be positive" in failure.diagnostics.single().message)
    }

    @Test
    fun aNewerScriptSupersedesOneStillWaiting() {
        Gate.reset()
        // the first holds the thread until the test lets it go, so the next two have to wait
        val first = host.evaluate("io.groovebox.live.host.Gate.hold()\nbpm = 101")
        assertTrue(Gate.started.await(60, TimeUnit.SECONDS))
        val second = host.evaluate("bpm = 102")
        val third = host.evaluate("bpm = 103")
        Gate.release.countDown()

        assertEquals(101.0, (first.get(60, TimeUnit.SECONDS) as Evaluation.Success).jam.bpm)
        assertEquals(Evaluation.Superseded, second.get(60, TimeUnit.SECONDS))
        assertEquals(103.0, (third.get(60, TimeUnit.SECONDS) as Evaluation.Success).jam.bpm)
    }

    @Test
    fun closingSupersedesWhatIsWaiting() {
        // the warm-up holds the thread, so the request is still waiting when the host closes
        val host = KotlinScriptHost(warmUp = true)
        val waiting = host.evaluate("bpm = 90")
        host.close()

        assertEquals(Evaluation.Superseded, waiting.get(10, TimeUnit.SECONDS))
    }

    @Test
    fun closingAHostLetsTheScriptInHandFinishUninterrupted() {
        // An interrupt that lands while the compiler reads a jar closes the channel the compiler
        // shares across the JVM, and from then on no host finds even the standard library
        // ("Unresolved reference 'listOf'"). So closing waits the one in hand out, as superseding does.
        val other = KotlinScriptHost(warmUp = false)
        Gate.reset()
        val running = other.evaluate("io.groovebox.live.host.Gate.hold()\nbpm = 101")
        assertTrue(Gate.started.await(60, TimeUnit.SECONDS))
        other.close()
        Gate.release.countDown()

        val result = running.get(60, TimeUnit.SECONDS)
        assertEquals(101.0, (result as? Evaluation.Success)?.jam?.bpm, result.toString())
    }
}

/** A loop that neither checks nor waits. */
object Stubborn {
    @Volatile
    var go = false

    @JvmStatic
    fun run() {
        while (go) Thread.onSpinWait()
    }
}

/** Lets a test hold the host's thread inside a script, to queue requests behind it. */
object Gate {
    lateinit var started: CountDownLatch
    lateinit var release: CountDownLatch

    fun reset() {
        started = CountDownLatch(1)
        release = CountDownLatch(1)
    }

    @JvmStatic
    fun hold() {
        started.countDown()
        release.await(60, TimeUnit.SECONDS)
    }
}
