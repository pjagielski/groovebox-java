package io.groovebox.studio

import io.groovebox.live.engine.EffectNames
import io.groovebox.live.engine.JamBridge
import io.groovebox.live.engine.SynthNames
import io.groovebox.live.engine.SynthParamNames
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.melody.ChordSymbol
import io.groovebox.studio.script.ScriptFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * The studio's guide, `docs/studio.html`, against the studio: what a reader copies out of it has to
 * play, and what it lists has to be all there is.
 */
class StudioGuideTest {
    private val page = ScriptFiles.read(Path.of("../docs/studio.html"))

    /** A script of the page: the one it goes [after] is above it in the reader's editor. */
    private class Script(val text: String, val after: String?, val example: String?, val recordings: Boolean)

    private val scripts: Map<String, Script> = Regex("""<pre class="script"([^>]*)><code>(.*?)</code></pre>""", RegexOption.DOT_MATCHES_ALL)
        .findAll(page).associate { found ->
            fun attribute(name: String) = Regex("""\b$name="([^"]*)"""").find(found.groupValues[1])?.groupValues?.get(1)
            attribute("id")!! to Script(plain(found.groupValues[2]), attribute("data-after"), attribute("data-example"), attribute("data-needs") != null)
        }

    @Test
    fun everyScriptOfTheGuidePlays() {
        assertEquals(page.split("<pre class=\"script\"").size - 1, scripts.size, "each has an id of its own")
        KotlinScriptHost(warmUp = false).use { host ->
            for ((id, script) in scripts) {
                val result = host.evaluate(whole(script)).get(1, TimeUnit.MINUTES)
                val jam = (result as? Evaluation.Success)?.jam ?: error("$id does not run: $result")
                assertTrue(jam.tracks.all { it.notes.isNotEmpty() }, "$id has a track with nothing to play")
                // the recordings are the reader's own, so there it goes no further than the jam
                if (!script.recordings) JamBridge().compile(jam)
            }
        }
    }

    @Test
    fun theScriptOfTheReadmePlaysToo() {
        val script = Regex("```kotlin\n(.*?)```", RegexOption.DOT_MATCHES_ALL).find(ScriptFiles.read(Path.of("../README.md")))!!.groupValues[1]
        KotlinScriptHost(warmUp = false).use { host ->
            val result = host.evaluate(script).get(1, TimeUnit.MINUTES)
            JamBridge().compile((result as? Evaluation.Success)?.jam ?: error("it does not run: $result"))
        }
    }

    @Test
    fun theFinishedJamIsTheExampleOfTheStudio() {
        val (_, script) = scripts.entries.single { it.value.example != null }
        // but for the comment that says where it is from
        assertEquals(ScriptFiles.example(script.example!!).substringAfter("\n\n").trim(), script.text.trim())
        assertTrue(script.example in ScriptFiles.EXAMPLES)
    }

    @Test
    fun everyNameTheEngineKnowsIsInTheGuide() {
        val named = Regex("<code>([^<]*)</code>").findAll(page).map { plain(it.groupValues[1]) }.toSet()
        val known = SynthNames.known() + SynthParamNames.known() + EffectNames.known() + ChordSymbol.QUALITIES.keys.filter { it.isNotEmpty() }
        assertEquals(emptyList<String>(), known.filter { it !in named })
    }

    private fun whole(script: Script): String = script.after?.let { whole(scripts.getValue(it)) + "\n\n" }.orEmpty() + script.text

    private fun plain(html: String) = html.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}
