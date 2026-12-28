package io.groovebox.live.source

/**
 * One run of a script, which can be told to stop. A thread cannot be made to stop in Java, only
 * asked, so what may go round for ever asks here on every turn, with [check]: the DSL's endless
 * patterns as they make each value, and the script's own loops and functions, into whose compiled
 * code the script host puts the call.
 */
class ScriptRun {
    @Volatile
    private var stopped: String? = null

    /** Makes the next [check] on the run's thread throw, saying [why]. */
    fun stop(why: String) {
        stopped = why
    }

    /** Runs [body] as this run, on the calling thread. */
    fun <T> of(body: () -> T): T {
        val before = running.get()
        running.set(this)
        try {
            return body()
        } finally {
            running.set(before)
        }
    }

    companion object {
        private val running = ThreadLocal<ScriptRun?>()

        /** Throws [ScriptStopped] if this thread runs a script that was told to stop. */
        @JvmStatic
        fun check() {
            running.get()?.stopped?.let { throw ScriptStopped(it) }
        }
    }
}

/**
 * What ends a script that was told to stop. It is an error and not an exception, so that a script
 * that catches exceptions in its loop does not catch this and go on.
 */
class ScriptStopped(why: String) : Error(why)

/**
 * A pattern failed only as its notes were counted out, after the script had run past it, so the
 * script is not on the stack: [line] is the statement that added the pattern, and the cause what went wrong.
 */
class PatternFailed(val line: Place, cause: Throwable) : RuntimeException(cause.message, cause)
