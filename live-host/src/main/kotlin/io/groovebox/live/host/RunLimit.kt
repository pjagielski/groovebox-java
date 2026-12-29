package io.groovebox.live.host

import io.groovebox.live.source.ScriptRun
import io.groovebox.live.source.ScriptStopped
import java.lang.management.ManagementFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Runs a script on a thread of its own for as long as [limit], so one that never ends does not hold
 * up those after it. One that collects values without end would fill the memory sooner than that,
 * and the audio thread fails with everything else when there is none left, so what a script
 * allocates has a limit too.
 *
 * A script over either is told to stop first; if it does not, it is interrupted, which wakes it if
 * it waits for something; and if even that does nothing, it is let go of: its thread runs on, below
 * everything else, until the studio is closed.
 */
internal class RunLimit(private val limit: Duration) {
    /** What [body] makes, or what it throws; [ScriptStopped] when it took too long or too much. */
    fun <T> run(body: () -> T): T {
        val run = ScriptRun()
        val done = CompletableFuture<T>()
        val thread = Thread.ofPlatform().name("live-script-run").daemon().start {
            try {
                done.complete(run.of(body))
            } catch (e: Throwable) {
                done.completeExceptionally(e)
            }
        }
        val started = TimeSource.Monotonic.markNow()
        var why: String? = null
        while (why == null && !done.over(LOOK)) {
            if (started.elapsedNow() > limit) why = "was still running after $limit"
            if (memory.getThreadAllocatedBytes(thread.threadId()) > MOST_BYTES) why = "had made ${MOST_BYTES shr 20} MB of values"
        }
        if (why == null) return done.result()

        why = "The script $why and was stopped: a loop or a pattern in it may never end"
        run.stop(why)
        if (!done.over(GRACE)) {
            // not the compiler's thread, whose jars an interrupt would close for the whole JVM
            thread.interrupt()
            if (!done.over(GRACE)) {
                thread.priority = Thread.MIN_PRIORITY
                throw ScriptStopped(why).at(thread.stackTrace)
            }
        }
        return try {
            done.result()
        } catch (e: InterruptedException) {
            throw ScriptStopped(why).at(e.stackTrace)
        }
    }

    // whether it is over within [time], well or badly
    private fun CompletableFuture<*>.over(time: Duration): Boolean = try {
        get(time.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        true
    } catch (e: TimeoutException) {
        false
    } catch (e: ExecutionException) {
        true
    }

    private fun <T> CompletableFuture<T>.result(): T = try {
        get()
    } catch (e: ExecutionException) {
        throw e.cause!!
    }

    // this error as if thrown where [stack] is
    private fun ScriptStopped.at(stack: Array<StackTraceElement>) = apply { stackTrace = stack }

    private companion object {
        val memory = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

        // the examples allocate 5 MB at most, and a list without end some megabytes a millisecond
        const val MOST_BYTES = 256L shl 20
        val LOOK = 5.milliseconds
        val GRACE = 300.milliseconds
    }
}
