package io.groovebox.bench

import io.groovebox.audio.AudioEngine
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.host.FakeScriptHost
import io.groovebox.live.host.ScriptHost

/**
 * Which script host and which engine a run measures, by the name given with `--host` and
 * `--engine`. The harness knows them only by their contracts, so a name is either one of the
 * presets here or the class name of an implementation with a public no-argument constructor:
 * when live-host and live-engine have real ones, `--host io.groovebox.live.host.<Its>` measures
 * them before anyone adds a preset, and the preset `live` is one line here.
 */
object Choices {
    /** punkt's script loader, in its own source set, compiled only with `-Ppunkt`. */
    const val PUNKT_HOST = "io.groovebox.bench.punkt.PunktScriptHost"

    /** The host a run uses when none is named: punkt's when it was built in, else the fake. */
    fun defaultHost(): String = if (present(PUNKT_HOST)) "punkt" else "fake"

    /** The host [name] names. */
    fun host(name: String): ScriptHost = when (name) {
        "punkt" -> if (present(PUNKT_HOST)) instance(PUNKT_HOST)
            else throw IllegalArgumentException("--host punkt: the bench was built without punkt; run it with -Ppunkt")
        // compiles nothing: what the engine does with no compiler beside it
        "fake" -> FakeScriptHost()
        else -> instance(name)
    }

    /** The engine [name] names; the bench's own takes the buffer and the kind of synths. */
    fun engine(name: String, buffer: AudioEngine.OutputBuffer, liveSynths: Boolean): LiveEngine = when (name) {
        "bench" -> BenchEngine(buffer, liveSynths)
        else -> instance(name)
    }

    private fun present(className: String) = runCatching { Class.forName(className) }.isSuccess

    private inline fun <reified T> instance(className: String): T {
        val type = try {
            Class.forName(className)
        } catch (_: ClassNotFoundException) {
            throw IllegalArgumentException("no ${T::class.simpleName} called $className on the classpath")
        }
        require(T::class.java.isAssignableFrom(type)) { "$className is not a ${T::class.simpleName}" }
        return T::class.java.cast(type.getDeclaredConstructor().newInstance())
    }
}
