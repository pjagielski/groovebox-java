package io.groovebox.live.host

import org.jetbrains.kotlin.scripting.ide_services.compiler.KJvmReplCompilerWithIdeServices
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicReference
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.createJvmCompilationConfigurationFromTemplate

/**
 * Asks the compiler what can be written at a place in a live script: `kotlin-scripting-ide-services`,
 * which completes the cells of a Kotlin notebook, given the script definition the scripts are compiled
 * by. So it knows the DSL, the block the place is in and the type before a dot, and it reads past an
 * error elsewhere in the script.
 *
 * It works on a thread of its own, below the others, and beside a compile rather than after it: an
 * evaluation never waits for it. Of the questions waiting only the newest is answered, one of what can be
 * written and one of the ways to call a function, which are asked at the same time.
 */
internal class Completer : AutoCloseable {
    private class Question<T>(val find: () -> List<T>) {
        val answer = CompletableFuture<List<T>>()
    }

    private companion object {
        const val WARM_ROUNDS = 8
    }

    private val host = BasicJvmScriptingHost()
    private val compilation = createJvmCompilationConfigurationFromTemplate<LiveScript>()
    private val waiting = AtomicReference<Question<Suggestion>?>()
    private val waitingForWays = AtomicReference<Question<Way>?>()
    private val thread: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "live-script-completer").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** What can be written at [offset] of [source], in the compiler's order; empty if a newer question came first. */
    fun ask(source: String, offset: Int): CompletableFuture<List<Suggestion>> = put(waiting, Question { complete(source, offset) })

    /** The ways to call the function whose name ends at [offset] of [source]; empty if a newer question came first. */
    fun ways(source: String, offset: Int): CompletableFuture<List<Way>> = put(waitingForWays, Question { findWays(source, offset) })

    private fun <T> put(waiting: AtomicReference<Question<T>?>, question: Question<T>): CompletableFuture<List<T>> {
        waiting.getAndSet(question)?.answer?.complete(emptyList())
        try {
            thread.execute {
                val next = waiting.getAndSet(null) ?: return@execute
                // nothing to suggest is no error to tell anybody of, whatever it came from
                next.answer.complete(runCatching { next.find() }.getOrDefault(emptyList()))
            }
        } catch (closed: RejectedExecutionException) {
            question.answer.complete(emptyList())
        }
        return question.answer
    }

    /**
     * Asks about [source] a few times over and throws the answers away: the first takes seconds, and the
     * fifth half of what the second does. A real question ends it.
     */
    fun warmUp(source: String) = try {
        thread.execute {
            for (round in 1..WARM_ROUNDS) if (waiting.get() == null && waitingForWays.get() == null && !thread.isShutdown) runCatching { complete(source, 0) }
        }
    } catch (closed: RejectedExecutionException) {
        // nobody is going to ask
    }

    override fun close() {
        // as in KotlinScriptHost, no interrupt: it could close a jar the whole JVM reads
        thread.shutdown()
        waiting.getAndSet(null)?.answer?.complete(emptyList())
        waitingForWays.getAndSet(null)?.answer?.complete(emptyList())
    }

    private fun findWays(source: String, offset: Int): List<Way> {
        val name = source.substring(0, offset).takeLastWhile { it.isLetterOrDigit() || it == '_' }
        // the names are told only between the brackets, and the ways apart only before them
        val named = complete(source.substring(0, offset) + "()" + source.substring(offset), offset + 1).filter { it.parameter }
        if (named.isEmpty()) return emptyList()
        val signatures = complete(source, offset).filter { it.name == name && it.signature.startsWith("(") }.map { it.signature }
        return Way.of(named.map { Parameter(it.name, it.type) }, signatures)
    }

    private fun complete(source: String, offset: Int): List<Suggestion> {
        val before = source.substring(0, offset)
        val at = SourceCode.Position(before.count { it == '\n' } + 1, offset - (before.lastIndexOf('\n') + 1) + 1, offset)
        // a new one each time: one that has read a script does not read it again as it was changed
        val compiler = KJvmReplCompilerWithIdeServices()
        val found = host.runInCoroutineContext { compiler.complete(source.toScriptSource("jam.live.kts"), at, compilation) }
        return (found as? ResultWithDiagnostics.Success)?.value.orEmpty().mapNotNull { variant ->
            val name = variant.text.takeWhile { it.isLetterOrDigit() || it == '_' }
            // Kotlin's `!in` and `!is` are no names
            if (name.isEmpty()) null else Suggestion(
                name,
                call = when {
                    variant.text.endsWith("()") -> Suggestion.Call.EMPTY
                    variant.text.endsWith("(") -> Suggestion.Call.ARGUMENTS
                    variant.text.trimEnd().endsWith("{") -> Suggestion.Call.BLOCK
                    else -> Suggestion.Call.NONE
                },
                signature = variant.displayText.removePrefix(name),
                type = if (variant.icon == "keyword") "" else variant.tail,
                keyword = variant.icon == "keyword",
                parameter = variant.text.endsWith(" = "),
            )
        }.toList()
    }
}
