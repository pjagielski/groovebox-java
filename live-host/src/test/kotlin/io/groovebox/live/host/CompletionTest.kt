package io.groovebox.live.host

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.TimeUnit

/** Asks the real compiler what can be written at the `§` of a script. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CompletionTest {
    private val host = KotlinScriptHost(warmUp = false)

    @AfterAll
    fun close() = host.close()

    private fun at(script: String): List<Suggestion> {
        val text = script.trimIndent()
        return host.complete(text.replace("§", ""), text.indexOf('§')).get(60, TimeUnit.SECONDS)
    }

    private fun namesAt(script: String) = at(script).map { it.name }.toSet()

    @Test
    fun aBlockOffersWhatIsWrittenInIt() {
        val jam = namesAt("bpm = 120\n§")
        assertTrue(jam.containsAll(setOf("bpm", "beats", "track", "master", "sounds", "repeat")), "$jam")

        val track = namesAt("""
            track("a") {
                §
            }
        """)
        assertTrue(track.containsAll(setOf("gain", "fx", "reverb", "repeat")), "$track")
        assertFalse("talkbox" in track, "that is the master's")

        assertTrue("talkbox" in namesAt("master { § }"))
    }

    @Test
    fun aDotOffersWhatGoesWithTheTypeBeforeIt() {
        val steps = namesAt("""track("a") { +repeat(1).§ }""")
        assertTrue(steps.containsAll(setOf("sample", "phrase")), "$steps")
        assertFalse("params" in steps, "a step is no synth's note yet")

        val notes = namesAt("""track("a") { +repeat(1).phrase().synth("acid").§ }""")
        assertTrue("params" in notes, "$notes")
    }

    @Test
    fun theScriptsOwnNamesAreOfferedAndAnErrorElsewhereIsReadPast() {
        val names = namesAt("""
            bpm =
            val warm = progression("Am9 Fmaj9")
            track("a") {
                +§
        """)
        assertTrue("warm" in names, "$names")
    }

    @Test
    fun aSuggestionSaysHowItIsCalled() {
        val found = at("""
            track("a") {
                §
            }
        """)
        assertEquals(Suggestion("gain", type = "Number"), found.first { it.name == "gain" })
        assertEquals(Suggestion("mute", Suggestion.Call.EMPTY, "()", "Unit"), found.first { it.name == "mute" })
        assertEquals(Suggestion("delay", Suggestion.Call.ARGUMENTS, "(Number, Number, Number = ...)", "Unit"), found.first { it.name == "delay" })
        assertEquals(Suggestion.Call.BLOCK, at("§").first { it.name == "master" }.call)
        assertTrue(found.first { it.name == "return" }.keyword)
    }

    @Test
    fun aScriptIsEvaluatedWhileTheCompilerIsAskedWhatFollows() {
        val asked = host.complete("track(\"a\") { +repeat(1). }", 24)
        val played = host.evaluate("track(\"a\") { +repeat(1).sample(\"bd\") }").get(60, TimeUnit.SECONDS)
        assertTrue(played is Evaluation.Success, "$played")
        assertTrue(asked.get(60, TimeUnit.SECONDS).any { it.name == "sample" })
    }

    @Test
    fun aClosedHostHasNothingToOffer() {
        val closed = KotlinScriptHost(warmUp = false).also { it.close() }
        assertEquals(emptyList<Suggestion>(), closed.complete("§", 0).get(5, TimeUnit.SECONDS))
    }
}
