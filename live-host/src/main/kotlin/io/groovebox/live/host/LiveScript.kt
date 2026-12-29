package io.groovebox.live.host

import io.groovebox.live.JamBuilder

import kotlin.script.experimental.annotations.KotlinScript
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.implicitReceivers
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.dependenciesFromClassContext
import kotlin.script.experimental.jvm.jvm

/**
 * The script definition of `*.live.kts`: a script needs no imports for the DSL, and runs on a
 * [JamBuilder], the receiver of `jam { }`, so `bpm = 124` and `track("bass") { … }` are the
 * jam's and a script is written as the body of a `jam { }` is. The definition is also
 * listed under `META-INF/kotlin/script/templates`, so an IDE that has this module on its
 * classpath reads `*.live.kts` files with the same imports and receiver.
 */
@KotlinScript(
    displayName = "Groovebox live script",
    fileExtension = "live.kts",
    compilationConfiguration = LiveScriptCompilation::class,
    evaluationConfiguration = LiveScriptEvaluation::class,
)
abstract class LiveScript

/**
 * The DSL packages every live script imports whole. A package of the DSL that a script should
 * read without an import goes here; a package that does not exist (yet) is a compile error in
 * every script, so it goes here when it does.
 */
val LIVE_IMPORTS: List<String> = listOf(
    "io.groovebox.live",
    "io.groovebox.live.pattern",
    "io.groovebox.live.param",
    "io.groovebox.live.fx",
    "io.groovebox.live.melody",
    // the scales' intervals by name, so a script says `minor` and not `Intervals.minor`
    "io.groovebox.live.melody.Intervals",
)

/**
 * How a live script is compiled: the DSL imported, a [JamBuilder] as its receiver, and the whole
 * classpath this module was loaded from, so a script reaches whatever the studio has.
 */
object LiveScriptCompilation : ScriptCompilationConfiguration({
    defaultImports(LIVE_IMPORTS.map { "$it.*" })
    implicitReceivers(JamBuilder::class)
    jvm {
        dependenciesFromClassContext(LiveScript::class, wholeClasspath = true)
    }
}) {
    private fun readResolve(): Any = LiveScriptCompilation
}

/**
 * How a live script runs: on the class loader of this module, so the [JamBuilder] and the DSL
 * classes the script sees are the very ones the host and the engine see. The receiver itself
 * is new for every run and is added by the host.
 */
object LiveScriptEvaluation : ScriptEvaluationConfiguration({
    jvm {
        baseClassLoader(LiveScript::class.java.classLoader)
    }
}) {
    private fun readResolve(): Any = LiveScriptEvaluation
}
