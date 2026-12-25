package io.groovebox.live.engine

import io.groovebox.live.source.ScriptRun
import io.groovebox.live.source.ScriptStopped
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Works computed params out with an end to it. They are the script's own code, called long after the
 * script has run, by the studio's thread and by the timer that follows the beat, and one that never
 * ends would hold both of them for good. It is told to stop as an endless script is, through its
 * [ScriptRun], and what comes of that is an [EndlessParam].
 */
internal object ParamLimit {
    // far longer than any param takes, and short enough for a window that does not answer
    private const val LIMIT_MILLIS = 1_000L
    private const val LOOK_MILLIS = 50L

    private class Watched(val run: ScriptRun, val until: Long)

    private val watched: MutableSet<Watched> = ConcurrentHashMap.newKeySet()

    init {
        val watch = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("live-param-limit").daemon().factory())
        watch.scheduleWithFixedDelay(::look, LOOK_MILLIS, LOOK_MILLIS, TimeUnit.MILLISECONDS)
    }

    private fun look() {
        val now = System.nanoTime()
        for (one in watched) if (now - one.until > 0) one.run.stop("A computed param never ends, and was stopped")
    }

    /** What [body] makes, or [EndlessParam] when it was still at it after the limit. */
    fun <T> run(body: () -> T): T {
        val run = ScriptRun()
        val one = Watched(run, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LIMIT_MILLIS))
        watched += one
        try {
            return run.of(body)
        } catch (stopped: ScriptStopped) {
            throw EndlessParam(stopped)
        } finally {
            watched -= one
        }
    }
}

/** A computed param had to be stopped. An exception, where the stop itself is an error that the script cannot catch. */
internal class EndlessParam(stopped: ScriptStopped) : IllegalStateException(stopped.message, stopped)
