package io.groovebox.studio

import io.groovebox.live.engine.JamBridge
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.melody.progression
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.model.Voice
import io.groovebox.session.DemoJam
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

/**
 * The scripts the studio offers, through the real compiler and the real bridge: the first thing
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

    @Test
    fun theDiscoExamplePlaysTheBoxsDemoNoteForNoteButForThePadsVoicing() = playsTheDemo("disco.live.kts")

    @Test
    fun theDiscoInPlainKotlinPlaysTheSame() = playsTheDemo("disco-kotlin.live.kts")

    private fun playsTheDemo(example: String) {
        KotlinScriptHost(warmUp = false).use { host ->
            val result = host.evaluate(ScriptFiles.example(example)).get(2, TimeUnit.MINUTES)
            val jam = (result as? Evaluation.Success)?.jam ?: error("$example did not run: $result")

            assertEquals(120.0, jam.bpm)
            assertEquals(32.0, jam.lengthBeats)
            assertEquals(listOf("drums", "lead", "pad", "bass"), jam.tracks.map { it.name })
            // the script works the notes out its own way; they must come out as the demo's do
            mapOf("lead" to DemoJam.lead(), "bass" to DemoJam.bass()).forEach { (name, demo) ->
                val script = jam.tracks.single { it.name == name }.notes.map { it as Synth }
                assertEquals(
                    demo.map { listOf(it.beat(), (it.voice() as Voice.Pitch).midiNote().toDouble(), it.durationBeats(), it.velocity().toDouble()) }
                        .sortedWith(compareBy({ it[0] }, { it[1] })),
                    script.map { listOf(it.beat, it.midinote.first().toDouble(), it.duration, it.amp.toDouble()) }
                        .sortedWith(compareBy({ it[0] }, { it[1] })),
                    name,
                )
            }
            // a kick on each beat and a hat on each sixteenth, whichever way the drums are written
            val drums = jam.tracks.single { it.name == "drums" }.notes.map { it as Sample }
            assertEquals((0 until 32).map { it.toDouble() to 1f }, drums.filter { it.name == "kick" }.map { it.beat to it.amp })
            assertEquals((0 until 128).map { it / 4.0 to if (it % 2 == 0) 0.5f else 0.25f },
                drums.filter { it.name == "closedHat" }.map { it.beat to it.amp })
            assertEquals(32 + 128, drums.size)
            // the pad plays the chords as the demo does, voiced by the DSL rather than by hand
            val pad = jam.tracks.single { it.name == "pad" }.notes.map { it as Synth }
            val chords = progression("Am9 Fmaj9 Dm9 E7b9")
            assertEquals(DemoJam.pad().map { listOf(it.beat(), it.durationBeats(), it.velocity().toDouble()) },
                pad.map { listOf(it.beat, it.duration, it.amp.toDouble()) })
            pad.forEach { assertTrue(chords[(it.beat / 4).toInt() % 4]!!.holds(it.midinote.first()), "$it") }
            JamBridge().compile(jam)
        }
    }
}
