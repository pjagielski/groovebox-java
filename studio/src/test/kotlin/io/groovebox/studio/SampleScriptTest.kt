package io.groovebox.studio

import io.groovebox.live.engine.JamBridge
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.KotlinScriptHost
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

/**
 * The script the studio opens on, through the real compiler and the real bridge: the first thing
 * anyone hears from the studio must not be an error.
 */
class SampleScriptTest {
    @Test
    fun theSampleCompilesAndTheEngineTakesItsJam() {
        KotlinScriptHost(warmUp = false).use { host ->
            val result = host.evaluate(ScriptFiles.sample()).get(2, TimeUnit.MINUTES)
            val jam = (result as? Evaluation.Success)?.jam ?: error("the sample did not run: $result")

            assertEquals(124.0, jam.bpm)
            assertEquals(8.0, jam.lengthBeats)
            assertEquals(listOf("drums", "acid", "lead"), jam.tracks.map { it.name })
            JamBridge().compile(jam)
        }
    }
}
