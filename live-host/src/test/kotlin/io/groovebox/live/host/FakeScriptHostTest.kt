package io.groovebox.live.host

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FakeScriptHostTest {
    @Test
    fun anErrorIsWhereTheWordIs() {
        val result = FakeScriptHost().evaluate("track(1)\n  play error here").get()

        val failure = result as Evaluation.Failure
        assertEquals(listOf(2 to 8), failure.diagnostics.map { it.line to it.column })
    }

    @Test
    fun aScriptWithNoErrorsMakesATrackForEachTrackLine() {
        val result = FakeScriptHost().evaluate("track(1)\ntrack(2)\n").get()

        assertEquals(2, (result as Evaluation.Success).jam.tracks.size)
    }
}
