package io.groovebox.bench

import io.groovebox.audio.AudioEngine
import io.groovebox.live.host.Evaluation
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale

/**
 * What one run of the bench is asked to do, from its command line: which host compiles the
 * script and which engine plays it, the output buffer, how many recompiles, how long to listen
 * before them and between them, and whether the script is played from the start.
 */
data class BenchOptions(
    val label: String = "run",
    val host: String = "live",
    // punkt's script is a small part of a jam, and the bench's engine has DemoJam under it
    val engine: String = if (host == "live") "live" else "bench",
    val script: File = File(if (host == "live") "scripts/live.live.kts" else "scripts/punkt.kts"),
    val buffer: AudioEngine.OutputBuffer = AudioEngine.DEFAULT_OUTPUT_BUFFER,
    val reloads: Int = 30,
    val baselineSeconds: Long = 15,
    val pauseMillis: Long = 1500,
    val prewarm: Boolean = false,
    val liveSynths: Boolean = true,
) {
    companion object {
        /** The options [args] give, the defaults for the rest. */
        fun parse(args: List<String>): BenchOptions {
            fun opt(name: String) = args.indexOf("--$name").takeIf { it >= 0 }?.let {
                args.getOrNull(it + 1) ?: throw IllegalArgumentException("--$name needs a value")
            }
            val defaults = opt("host")?.let { BenchOptions(host = it) } ?: BenchOptions()
            return BenchOptions(
                label = opt("label") ?: defaults.label,
                host = defaults.host,
                engine = opt("engine") ?: defaults.engine,
                script = opt("script")?.let(::File) ?: defaults.script,
                buffer = opt("buffer")?.let(AudioEngine.OutputBuffer::valueOf) ?: defaults.buffer,
                reloads = opt("reloads")?.toInt() ?: defaults.reloads,
                baselineSeconds = opt("baseline")?.toLong() ?: defaults.baselineSeconds,
                pauseMillis = opt("pause")?.toLong() ?: defaults.pauseMillis,
                prewarm = "--prewarm" in args,
                liveSynths = (opt("synths") ?: "live").let {
                    require(it == "live" || it == "raw") { "--synths is live or raw, not $it" }
                    it == "live"
                },
            )
        }
    }
}

/**
 * Plays a jam while a script host recompiles a script again and again in the same JVM, and
 * reports what that did to the output device: compile times, the lowest the device's queue got,
 * the longest block, and whether the device fell behind (an audible dropout). Every line it
 * prints starts with the run's label in brackets, and the last is the `SUMMARY` the suite reads.
 *
 * Each recompile changes the script a little (`val variant = 0` becomes the reload's number) so
 * that nothing could be cached, and its jam is published the moment it is ready.
 */
fun main(args: Array<String>) {
    val options = BenchOptions.parse(args.toList())
    val label = options.label
    fun say(text: String) = println(benchLine(label, ManagementFactory.getRuntimeMXBean().uptime / 1000.0, text))
    val original = options.script.readText()

    Choices.host(options.host).use { host ->
        Choices.engine(options.engine, options.buffer, options.liveSynths).use { engine ->
            if (options.prewarm) {
                // the script's tracks are in the jam from its first loop, so no new synth arrives mid-run
                when (val first = host.evaluate(original).get()) {
                    is Evaluation.Success -> engine.publish(first.jam)
                    is Evaluation.Failure -> error("the script did not evaluate before playing: ${told(first)}")
                    Evaluation.Superseded -> error("the script was superseded before playing")
                }
            }
            engine.play()
            val live = engine.live() ?: error("${options.engine} has no live session to watch")
            fun checkSession() = checkRendering(live.failure().orElse(null), ::say)
            Watch(live).use { watch ->
                Thread.sleep(3000) // let the line fill and the JIT settle a little
                checkSession()
                watch.startLag()
                watch.reset()
                val gcs = ManagementFactory.getGarbageCollectorMXBeans().joinToString("/") { it.name }
                say("host=${options.host} engine=${options.engine} synths=${if (options.liveSynths) "live" else "raw"} " +
                    "buffer=${options.buffer} (%.1f ms), gc=$gcs".format(Locale.ROOT, live.diagnostics().bufferMillis()))

                Thread.sleep(options.baselineSeconds * 1000)
                checkSession()
                val baseline = watch.reset()
                say("baseline %ds: minQueued=%.1f ms meanRender=%.2f ms maxRender=%.2f ms low=%d lag=%.1f ms".format(Locale.ROOT,
                    options.baselineSeconds, baseline.minQueuedMillis, baseline.meanRenderMillis, baseline.maxRenderMillis, baseline.lowSamples,
                    watch.maxLagMillis))

                val compileTimes = mutableListOf<Long>()
                var failures = 0
                var worst = Watch.Window(Double.MAX_VALUE, 0.0, 0, 0.0)
                for (i in 0 until options.reloads) {
                    val t0 = System.nanoTime()
                    val evaluation = host.evaluate(original.replace("val variant = 0", "val variant = $i")).get()
                    checkSession()
                    val notes = when (evaluation) {
                        is Evaluation.Success -> {
                            engine.publish(evaluation.jam)
                            evaluation.jam.tracks.sumOf { it.notes.size }.toString()
                        }
                        is Evaluation.Failure -> {
                            failures++
                            "failed: " + told(evaluation)
                        }
                        Evaluation.Superseded -> "superseded"
                    }
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    compileTimes += ms
                    Thread.sleep(options.pauseMillis)
                    checkSession()
                    val window = watch.reset()
                    worst = Watch.Window(minOf(worst.minQueuedMillis, window.minQueuedMillis),
                        maxOf(worst.maxRenderMillis, window.maxRenderMillis), worst.lowSamples + window.lowSamples,
                        maxOf(worst.meanRenderMillis, window.meanRenderMillis))
                    say("reload %2d: compile=%5d ms notes=%s minQueued=%5.1f ms meanRender=%5.2f ms maxRender=%5.2f ms low=%d lag=%.1f ms".format(Locale.ROOT,
                        i, ms, notes, window.minQueuedMillis, window.meanRenderMillis, window.maxRenderMillis, window.lowSamples, watch.maxLagMillis))
                }
                watch.spikes.toList().forEach {
                    say("spike at %.1fs: a block took %.1f ms, %.0f of them on a CPU".format(Locale.ROOT, it.uptimeSeconds, it.renderMillis, it.cpuMillis))
                }
                watch.lows.toList().forEach {
                    say("low queue at %.1fs for %.1f ms: longest gap between blocks %.1f ms, clock leapt %.1f ms".format(Locale.ROOT,
                        it.uptimeSeconds, it.millis, it.gapMillis, it.leapMillis))
                }
                checkSession()
                val sorted = compileTimes.sorted()
                say(("SUMMARY compile first=%d median=%d max=%d ms | worst minQueued=%.1f ms (baseline %.1f) | " +
                    "low samples=%d | worst render=%.2f ms | lag growth=%.1f ms | clock jumps=%d | failures=%d").format(Locale.ROOT,
                    compileTimes.firstOrNull() ?: 0, sorted.getOrElse(sorted.size / 2) { 0 }, sorted.lastOrNull() ?: 0,
                    worst.minQueuedMillis, baseline.minQueuedMillis, worst.lowSamples, worst.maxRenderMillis,
                    watch.maxLagMillis, watch.clockJumps, failures))
            }
        }
    }
}

private fun told(failure: Evaluation.Failure) = failure.diagnostics.joinToString("; ") { "${it.line}:${it.column} ${it.message}" }

/**
 * A line of a run's output: its label, the seconds the JVM has been up, as its own -Xlog lines have
 * them, to lay the two side by side, and the [text]. The suite finds the run's summary by this shape.
 */
internal fun benchLine(label: String, uptimeSeconds: Double, text: String) =
    "[$label] %.1fs ".format(Locale.ROOT, uptimeSeconds) + text

internal fun checkRendering(failure: Throwable?, say: (String) -> Unit) {
    if (failure == null) return
    // An evaluation can fail while the old jam plays on. A stopped renderer leaves
    // nothing to measure, so the suite needs both the reason and a failed exit.
    say("SUMMARY INVALID render failure: $failure")
    throw IllegalStateException("render failure", failure)
}
