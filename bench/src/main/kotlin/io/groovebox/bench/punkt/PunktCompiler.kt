package io.groovebox.bench.punkt

import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.ScriptHost
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicLong

/** Serializes access to punkt's scripting host and the file it compiles. */
internal class PunktCompiler(private val evaluateNow: (String) -> Evaluation) : ScriptHost {
    private val compiler = Executors.newSingleThreadExecutor { Thread(it, "punkt-compile").apply { isDaemon = true } }
    private val latest = AtomicLong()

    override fun evaluate(source: String): CompletableFuture<Evaluation> {
        val request = latest.incrementAndGet()
        return try {
            CompletableFuture.supplyAsync({
                if (compiler.isShutdown || request != latest.get()) Evaluation.Superseded else evaluateNow(source)
            }, compiler)
        } catch (_: RejectedExecutionException) {
            CompletableFuture.completedFuture(Evaluation.Superseded)
        }
    }

    override fun close() {
        // The drained tasks can only return Superseded now. Let them complete their
        // futures here, without waiting for the script still on the compiler thread.
        compiler.shutdownNow().forEach { it.run() }
    }
}
