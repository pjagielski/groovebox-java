package io.groovebox.live.host

import io.groovebox.live.LiveJam
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration

/**
 * Compiles and runs a `*.live.kts` script into a [LiveJam]. It compiles on a thread of its own,
 * never the caller's, and a newer request supersedes one still waiting, so the studio can ask
 * again as fast as it likes and only the newest is worth hearing.
 */
interface ScriptHost : AutoCloseable {
    /** Compiles and runs [source]; the future completes with what came of it, and never fails. */
    fun evaluate(source: String): CompletableFuture<Evaluation>

    /**
     * What can be written at [offset] of [source], as far as the compiler can tell; the future never
     * fails, and is empty from a host that cannot tell or when a newer question came before the answer.
     */
    fun complete(source: String, offset: Int): CompletableFuture<List<Suggestion>> =
        CompletableFuture.completedFuture(emptyList())

    /**
     * The ways to call the function whose name ends at [offset] of [source], where it is written without its
     * brackets, and what each takes. The future never fails, and is empty as that of [complete] is.
     */
    fun ways(source: String, offset: Int): CompletableFuture<List<Way>> =
        CompletableFuture.completedFuture(emptyList())

    /** Lets go of the compiler and its thread. */
    override fun close() {}
}

/** What came of evaluating a script: a jam, errors, or nothing because a newer one came. */
sealed interface Evaluation {
    /** The script ran and made [jam]; [warnings] are for the editor, not a reason to stop. */
    data class Success(val jam: LiveJam, val timings: Timings, val warnings: List<Diagnostic> = emptyList()) : Evaluation

    /**
     * The script did not compile, or threw while it ran. The jam that played before plays on.
     * [timings] is null when it failed before the compiler was reached.
     */
    data class Failure(val diagnostics: List<Diagnostic>, val timings: Timings?) : Evaluation

    /** A newer script was asked for before this one was compiled, so it never was. */
    data object Superseded : Evaluation
}

/**
 * A message from the compiler or from the script running, where it is in the source: [line] and
 * [column] count from 1, and are null when the message belongs to no place in it.
 */
data class Diagnostic(
    val severity: Severity,
    val message: String,
    val line: Int? = null,
    val column: Int? = null,
    val endLine: Int? = null,
    val endColumn: Int? = null,
) {
    /** How bad it is: an error stops the script, a warning does not. */
    enum class Severity { ERROR, WARNING }
}

/**
 * A [name] that can be written at a place in a script: a function with its [signature], the brackets
 * with the types it takes, or a property or a [keyword] with none; and the [type] of what it gives. Or it
 * is a [parameter] of the call the place is in, to be given by its name, and the type is its own.
 */
data class Suggestion(
    val name: String,
    val call: Call = Call.NONE,
    val signature: String = "",
    val type: String = "",
    val keyword: Boolean = false,
    val parameter: Boolean = false,
) {
    /** What is written after a name to call it: nothing, `()`, `(…)` with something in it, or `{ … }`. */
    enum class Call { NONE, EMPTY, ARGUMENTS, BLOCK }
}

/** How long a script took to compile and then to run, for the studio's status line. */
data class Timings(val compile: Duration, val run: Duration)
