package io.groovebox.studio

import io.groovebox.live.LiveJam
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.Timings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class PublishedTest {
    private val ran = Evaluation.Success(LiveJam.silent(), Timings(200.milliseconds, 5.milliseconds), emptyList())

    @Test
    fun aJamTheEngineTakesIsASuccessAsItWas() {
        var published: LiveJam? = null
        assertSame(ran, Studio.published(ran) { published = it })
        assertSame(ran.jam, published)
    }

    @Test
    fun aJamTheEngineRefusesIsAnErrorInTheScriptWithTheEnginesReason() {
        val result = Studio.published(ran) { throw IllegalArgumentException("Unknown synth \"moog\"") }

        val failure = result as Evaluation.Failure
        assertEquals(listOf(Diagnostic(Diagnostic.Severity.ERROR, "Unknown synth \"moog\"")), failure.diagnostics)
        assertEquals(ran.timings, failure.timings)
        assertEquals("1 error: Unknown synth \"moog\" · compiled in 200 ms, ran in 5 ms · the old jam plays on", Readouts.status(failure))
    }
}
