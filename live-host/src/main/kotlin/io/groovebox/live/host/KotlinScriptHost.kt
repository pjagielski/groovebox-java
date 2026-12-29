package io.groovebox.live.host

import io.groovebox.live.JamBuilder
import io.groovebox.live.source.PatternFailed
import io.groovebox.live.source.ScriptSource
import io.groovebox.live.source.ScriptStopped

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.api.implicitReceivers
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.createJvmCompilationConfigurationFromTemplate
import kotlin.script.experimental.jvmhost.createJvmEvaluationConfigurationFromTemplate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The [ScriptHost] that compiles `*.live.kts` with the Kotlin compiler in this JVM. One scripting
 * host and one compilation configuration serve the whole session, as in punkt, since building
 * them again for each script costs as much as a compile.
 *
 * Scripts compile one at a time on a thread of its own. A request that comes while another
 * compiles waits; a newer one supersedes it, so what is compiled next is always the newest
 * source and nobody waits on code already out of date. The one compiling is not interrupted:
 * the compiler does not stop cleanly, and it is done in a few hundred milliseconds anyway.
 *
 * A script then runs on another thread for at most [limit]. One that never ends is stopped there
 * and fails on the line it was at, so the next is compiled as if nothing had happened.
 *
 * The first compile in a JVM loads and JITs the compiler and takes seconds; with [warmUp] the
 * host compiles a small script at once, on its thread, so that the first one a person asks for
 * is a warm one. A request made during the warm-up waits for it. What can be written where is worked
 * out beside all that, by a [Completer].
 */
class KotlinScriptHost(warmUp: Boolean = true, private val limit: Duration = 2.seconds) : ScriptHost {
    private val host = BasicJvmScriptingHost()
    private val compilation = createJvmCompilationConfigurationFromTemplate<LiveScript>()
    private val evaluation = createJvmEvaluationConfigurationFromTemplate<LiveScript>()

    private val thread: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "live-script-host").apply { isDaemon = true }
    }

    private val completer = Completer()

    // the one request waiting for the thread, if any; the thread takes whatever is here when it
    // gets to it, so a request replaced before then is never compiled
    private val waiting = AtomicReference<Request?>()

    /** When the warm-up is done, with how long it took, or null without one or if it failed. */
    val warmedUp: CompletableFuture<Timings?> = CompletableFuture()

    init {
        if (warmUp) {
            thread.execute {
                val result = run(WARM_UP)
                // the completion's part of the compiler is another, and as cold
                completer.warmUp(WARM_UP)
                warmedUp.complete((result as? Evaluation.Success)?.timings)
            }
        } else {
            warmedUp.complete(null)
        }
    }

    override fun evaluate(source: String): CompletableFuture<Evaluation> {
        val request = Request(source)
        waiting.getAndSet(request)?.result?.complete(Evaluation.Superseded)
        try {
            thread.execute {
                val next = waiting.getAndSet(null) ?: return@execute
                next.result.complete(run(next.source))
            }
        } catch (closed: java.util.concurrent.RejectedExecutionException) {
            request.result.complete(Evaluation.Superseded)
        }
        return request.result
    }

    override fun complete(source: String, offset: Int): CompletableFuture<List<Suggestion>> = completer.ask(source, offset)

    override fun ways(source: String, offset: Int): CompletableFuture<List<Way>> = completer.ways(source, offset)

    override fun close() {
        completer.close()
        // Not shutdownNow: an interrupt that lands while the compiler reads a jar closes the
        // channel the compiler shares across the JVM, and every host after that fails to find even
        // the standard library. The compile in hand finishes on its daemon thread, and nothing
        // queued behind it runs, as the request waiting is superseded here.
        thread.shutdown()
        waiting.getAndSet(null)?.result?.complete(Evaluation.Superseded)
        // a host closed before its warm-up is done does not wait for it to say so
        warmedUp.complete(null)
    }

    /** Compiles and runs [source]; anything at all that goes wrong is a [Evaluation.Failure]. */
    private fun run(source: String): Evaluation = try {
        compileAndRun(source)
    } catch (e: Throwable) {
        Evaluation.Failure(listOf(Diagnostic(Diagnostic.Severity.ERROR, describe(e))), null)
    }

    private fun compileAndRun(source: String): Evaluation {
        val compileStart = System.nanoTime()
        val compiled = host.runInCoroutineContext { host.compiler(source.toScriptSource(SCRIPT_NAME), compilation) }
        val compileTime = since(compileStart)
        val warnings = diagnostics(compiled.reports)
        if (compiled !is ResultWithDiagnostics.Success) {
            return Evaluation.Failure(warnings, Timings(compileTime, Duration.ZERO))
        }

        val script = StoppableScript.of(compiled.value)
        val runStart = System.nanoTime()
        return try {
            RunLimit(limit).run {
                // the DSL reads the source as the script runs, to know where each note is written
                ScriptSource.reading(source, SCRIPT_NAME) { run(script, source, warnings, compileTime, runStart) }
            }
        } catch (e: ScriptStopped) {
            failure(e, source, warnings, compileTime, runStart)
        }
    }

    private fun run(
        compiled: CompiledScript, source: String, warnings: List<Diagnostic>, compileTime: Duration, runStart: Long,
    ): Evaluation {
        // a new scope each run, so nothing of one script's tracks leaks into the next
        val scope = JamBuilder()
        val ran = host.runInCoroutineContext {
            host.evaluator(compiled, ScriptEvaluationConfiguration(evaluation) {
                implicitReceivers(scope)
            })
        }
        val jam = (ran as? ResultWithDiagnostics.Success)?.let { result ->
            when (val value = result.value.returnValue) {
                is ResultValue.Error -> return failure(value.error, source, warnings, compileTime, runStart)
                is ResultValue.NotEvaluated -> null
                else -> try {
                    // its computed params are worked out here first, under the limit the script has
                    scope.toJam().also { it.compute(0.0) }
                } catch (e: Throwable) {
                    return failure(e, source, warnings, compileTime, runStart)
                }
            }
        }
        val timings = Timings(compileTime, since(runStart))
        if (jam == null) return Evaluation.Failure(warnings + diagnostics(ran.reports), timings)
        return Evaluation.Success(jam, timings, warnings)
    }

    /**
     * The script threw [error], or made a jam that could not be: the error goes where the
     * script was when it threw, as near as the stack says, which is a line and not a column.
     */
    private fun failure(
        thrown: Throwable, source: String, warnings: List<Diagnostic>, compileTime: Duration, runStart: Long,
    ): Evaluation.Failure {
        val error = if (thrown is PatternFailed) thrown.cause!! else thrown
        val line = error.stackTrace.firstOrNull { it.fileName == SCRIPT_NAME && it.lineNumber > 0 }?.lineNumber
            ?: (thrown as? PatternFailed)?.let { failed -> source.take(failed.line.start).count { it == '\n' } + 1 }
        // only the limit interrupts a script, and it knows what to say of it
        if (error is InterruptedException) throw error
        val message = if (error is ScriptStopped) error.message!! else describe(error)
        val lineText = line?.let { source.lines().getOrNull(it - 1) }
        val diagnostic = if (lineText == null) {
            Diagnostic(Diagnostic.Severity.ERROR, message)
        } else {
            Diagnostic(Diagnostic.Severity.ERROR, message, line, 1, line, lineText.length + 1)
        }
        return Evaluation.Failure(warnings + diagnostic, Timings(compileTime, since(runStart)))
    }

    private class Request(val source: String) {
        val result = CompletableFuture<Evaluation>()
    }

    private companion object {
        // the name the compiler gives the script, and that its stack frames carry
        const val SCRIPT_NAME = "jam.live.kts"

        // enough to load the compiler, the DSL and the receiver, and to JIT the hot paths
        val WARM_UP = """
            bpm = 120
            beats = 4
            track("warm-up") {
                +Sample(0.0, 0.25, "bd")
                gain = 0.5
            }
        """.trimIndent()

        fun since(start: Long) = (System.nanoTime() - start).nanoseconds

        fun describe(e: Throwable) = "${e::class.simpleName}: ${e.message ?: "no message"}"

        /** The compiler's messages as the editor's, leaving out its debug and info chatter. */
        fun diagnostics(reports: List<ScriptDiagnostic>): List<Diagnostic> = reports.mapNotNull { report ->
            val severity = when (report.severity) {
                ScriptDiagnostic.Severity.FATAL, ScriptDiagnostic.Severity.ERROR -> Diagnostic.Severity.ERROR
                ScriptDiagnostic.Severity.WARNING -> Diagnostic.Severity.WARNING
                else -> return@mapNotNull null
            }
            val location: SourceCode.Location? = report.location
            val message = report.exception?.let { "${report.message}: ${describe(it)}" } ?: report.message
            Diagnostic(
                severity, message,
                location?.start?.line, location?.start?.col,
                location?.end?.line, location?.end?.col,
            )
        }
    }
}
