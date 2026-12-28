package io.groovebox.studio

import io.groovebox.live.engine.JamBridge
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.melody.progression
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.model.Voice
import io.groovebox.session.DemoJam
import io.groovebox.studio.script.ScriptFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * The scripts the studio offers, through the real compiler and the real bridge: the first thing
 * anyone hears from the studio must not be an error.
 */
class SampleScriptTest {
    @Test
    fun theSampleCompilesAndTheEngineTakesItsJam() {
        KotlinScriptHost(warmUp = false).use { host ->
            val result = host.evaluate(ScriptFiles.example("sample.live.kts")).get(2, TimeUnit.MINUTES)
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

    /** Its recordings are not here to be played, so it goes no further than the jam. */
    @Test
    fun stillRuns() {
        KotlinScriptHost(warmUp = false).use { host ->
            val result = host.evaluate(ScriptFiles.read(Path.of("../examples/still.live.kts"))).get(2, TimeUnit.MINUTES)
            val jam = (result as? Evaluation.Success)?.jam ?: error("still did not run: $result")

            assertEquals(96.0 to 8.0, jam.bpm to jam.lengthBeats)
            assertEquals(listOf("../punkt-work", "../kotlin-tracker/sounds"), jam.sounds)
            val loops = jam.tracks.flatMap { it.notes }.filterIsInstance<Loop>()
            assertEquals(setOf("mk-vox-A", "solenoid_3", "echoes-beat", "mk-hats", "dl-attic"), loops.map { it.name }.toSet())
            val synths = jam.tracks.associate { track -> track.name to track.notes.filterIsInstance<Synth>().map { it.midinote.first() } }
            // Am, a note of the chord a sixteenth, every third from the second an octave down
            assertEquals(listOf(60, 52, 69, 59), synths.getValue("tb303").take(4))
            assertEquals(listOf(45, 47, 40, 40), synths.getValue("left hand"))
            assertEquals(listOf(33, 35, 28, 28), synths.getValue("bass"))
            assertEquals(listOf(0.0, 3.0, 4.0, 7.0), jam.tracks.single { it.name == "bass" }.notes.map { it.beat })

            // the beat alone is heard, and the layers wait for their pads
            assertEquals(listOf("piano", "left hand", "bass", "drums"), jam.tracks.filter { !it.muted }.map { it.name })
            val drums = jam.tracks.single { it.name == "drums" }.notes.filterIsInstance<Sample>()
            assertEquals(setOf("bd_haus", "sd", "snare_3", "hho"), drums.map { it.name }.toSet())
            assertEquals(listOf(0.0, 1.25, 2.0, 4.0, 5.25, 6.0), drums.filter { it.name == "bd_haus" }.map { it.beat })
            val piano = jam.tracks.single { it.name == "piano" }
            val chords = piano.notes.filterIsInstance<Synth>().sortedBy { it.beat }.chunked(3)
            assertEquals(16, chords.size)
            assertEquals(listOf(listOf(84, 88, 93) to 8, listOf(83, 88, 93) to 3, listOf(83, 88, 91) to 5), chords.map { chord -> chord.map { it.midinote.first() }.sorted() }.groupingBy { it }.eachCount().toList())
            assertEquals(listOf(0.0, 0.04, 0.09), chords.first().map { it.beat })
        }
    }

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
