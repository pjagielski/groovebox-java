package io.groovebox.studio

import io.groovebox.live.engine.JamBridge
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.studio.script.ScriptFiles
import java.util.concurrent.TimeUnit

/**
 * What the studio does with `--check`: it runs the example scripts through the compiler and the engine's
 * bridge, and asks for a completion, with no window and no sound. The packaged studio has a Java runtime
 * cut down to the modules it is known to need, and one that is missing shows only when the code that wants
 * it runs, so the build starts each package this way before anyone downloads it.
 */
internal object StudioCheck {
    /** What went wrong with [scripts], by the name of each, a line for every fault; empty when all is well. */
    fun faults(scripts: Map<String, String>): List<String> = KotlinScriptHost(warmUp = false).use { host ->
        scripts.mapNotNull { (name, source) ->
            when (val result = host.evaluate(source).get(2, TimeUnit.MINUTES)) {
                is Evaluation.Success -> runCatching { JamBridge().compile(result.jam) }.exceptionOrNull()?.let { "$name: $it" }
                is Evaluation.Failure -> "$name: " + result.diagnostics.joinToString("; ") { it.message }
                Evaluation.Superseded -> "$name: never compiled"
            }
        } + listOfNotNull("completion: nothing is offered for rep".takeIf {
            host.complete("track(\"a\") { rep", 16).get(2, TimeUnit.MINUTES).none { it.name == "repeat" }
        })
    }

    /** The faults of every example the studio ships. */
    fun examples(): List<String> = faults(ScriptFiles.EXAMPLES.keys.associateWith(ScriptFiles::example))
}
