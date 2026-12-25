package io.groovebox.studio.session

import io.groovebox.live.LiveJam
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.Timings
import io.groovebox.studio.Readouts
import io.groovebox.studio.Studio
import javax.sound.sampled.LineUnavailableException
import kotlin.time.Duration.Companion.milliseconds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PublishedTest {
    private val ran = Evaluation.Success(LiveJam.silent(), Timings(200.milliseconds, 5.milliseconds), emptyList())

    @Test
    fun aJamTheEngineTakesIsASuccessAsItWas() {
        var published: LiveJam? = null
        assertSame(ran, ScriptSession.published(ran) { published = it })
        assertSame(ran.jam, published)
    }

    @Test
    fun aJamTheEngineRefusesIsAnErrorInTheScriptWithTheEnginesReason() {
        val result = ScriptSession.published(ran) { throw IllegalArgumentException("Unknown synth \"moog\"") }

        val failure = result as Evaluation.Failure
        assertEquals(listOf(Diagnostic(Diagnostic.Severity.ERROR, "Unknown synth \"moog\"")), failure.diagnostics)
        assertEquals(ran.timings, failure.timings)
        assertEquals("1 error: Unknown synth \"moog\" · compiled in 200 ms, ran in 5 ms · the old jam plays on", Readouts.status(failure))
    }

    @Test
    fun aJamThatFailsInAnyOtherWayIsAnErrorInTheScriptToo() {
        val result = ScriptSession.published(ran) { listOf(1)[5] }
        val message = (result as Evaluation.Failure).diagnostics.single().message
        assertTrue("OutOfBounds" in message, message)
    }

    @Test
    fun aDeviceThatCannotBeOpenedSaysWhy() {
        assertEquals("line in use", ScriptSession.failureOf { throw LineUnavailableException("line in use") })
        assertNull(ScriptSession.failureOf { })
    }
}
