package io.groovebox.bench

import io.groovebox.audio.AudioEngine
import java.lang.management.ManagementFactory
import kotlin.math.abs

/**
 * Watches a playing session's output line from a thread of its own, once a millisecond: how
 * little the device had queued at worst, the longest a block took to render, and whether the
 * device fell behind the wall clock, which is what an audible dropout is. The queue and the render
 * time are kept per window, from one [reset] to the next; the lag since [startLag].
 */
class Watch(private val live: AudioEngine.LiveSession) : AutoCloseable {
    /**
     * What one window saw: the lowest queue, the longest block, how often less than a block was
     * queued, and what a block took on average, which is the load the jam itself is.
     */
    data class Window(val minQueuedMillis: Double, val maxRenderMillis: Double, val lowSamples: Int, val meanRenderMillis: Double)

    /**
     * A block that took longer than two blocks last: when, in the JVM's uptime, and how much of its
     * time the audio thread was on a CPU. Little of it means the thread was kept waiting for a
     * core; nearly all means the work itself was slow, as code the JIT has thrown away is.
     * Windows counts CPU time in steps of 16 ms, so it is a hint and not a measure.
     */
    data class Spike(val uptimeSeconds: Double, val renderMillis: Double, val cpuMillis: Double)

    /** Every spike since the start, oldest first. */
    val spikes: MutableList<Spike> = java.util.Collections.synchronizedList(mutableListOf())

    /**
     * A time the device said it had less than a block queued: when, for how long, the longest the
     * audio thread went without finishing a block in the quarter of a second before its end, and
     * how far the device's clock leapt meanwhile. A queue of several blocks cannot run dry while blocks keep
     * coming, so a low queue with a short gap is the device misreporting, as a leap of its clock is.
     */
    data class Low(val uptimeSeconds: Double, val millis: Double, val gapMillis: Double, val leapMillis: Double)

    /** Every low queue since the start, oldest first. */
    val lows: MutableList<Low> = java.util.Collections.synchronizedList(mutableListOf())

    // when each of the last blocks was seen done, and when the low queue under way began
    private val blocks = ArrayDeque<Double>()
    private var lowSince = Double.NaN
    private var lagBeforeLow = 0.0

    private val threads = ManagementFactory.getThreadMXBean()
    private val audioThread = threads.getThreadInfo(threads.allThreadIds).filterNotNull()
        .first { it.threadName == "live-render" }.threadId
    // the audio thread's CPU time at each of the last looks, to read a block's off once it is done
    private val cpuTimes = ArrayDeque<Pair<Double, Double>>()
    private var previousRender = 0.0

    @Volatile private var running = true
    @Volatile private var minQueued = Double.MAX_VALUE
    @Volatile private var maxRender = 0.0
    @Volatile private var lowSamples = 0
    @Volatile private var renderSum = 0.0
    @Volatile private var looks = 0
    private var previousLag = Double.NaN
    @Volatile private var lag: Lag? = null

    /** How often the device's clock jumped and was stepped over rather than counted as lag. */
    val clockJumps get() = lag?.clockJumps ?: 0

    /** How far the device has fallen behind the wall clock since [startLag], at worst, in ms. */
    val maxLagMillis get() = lag?.maxLagMillis ?: 0.0

    // less than a block queued means the next one has to be ready within a block's time
    private val blockMillis = AudioEngine.DEFAULT_BLOCK_SIZE * 1000.0 / AudioEngine.DEFAULT_SAMPLE_RATE

    private val thread = Thread.ofPlatform().name("watch").daemon().start {
        while (running) {
            val d = live.diagnostics()
            if (d.queuedMillis() < minQueued) minQueued = d.queuedMillis()
            if (d.renderMillis() > maxRender) maxRender = d.renderMillis()
            if (d.queuedMillis() < blockMillis) lowSamples++
            renderSum += d.renderMillis()
            spike(d.renderMillis())
            looks++
            val now = currentLag()
            low(d.queuedMillis(), now)
            lag?.sample(now)
            previousLag = now
            Thread.sleep(1)
        }
    }

    private fun spike(render: Double) {
        val at = System.nanoTime() / 1e6
        val cpu = threads.getThreadCpuTime(audioThread) / 1e6
        cpuTimes.addLast(at to cpu)
        while (at - cpuTimes.first().first > 1000) cpuTimes.removeFirst()
        // the last block's time stays up until the next is done, so only a new one counts
        if (render != previousRender && render > 2 * blockMillis) {
            val before = cpuTimes.lastOrNull { it.first <= at - render } ?: cpuTimes.first()
            spikes += Spike(ManagementFactory.getRuntimeMXBean().uptime / 1000.0, render, cpu - before.second)
        }
        if (render != previousRender) blocks.addLast(at)
        previousRender = render
    }

    private fun low(queued: Double, lag: Double) {
        val at = System.nanoTime() / 1e6
        if (queued < blockMillis) {
            if (lowSince.isNaN()) {
                lowSince = at
                lagBeforeLow = previousLag
            }
        } else if (!lowSince.isNaN()) {
            while (blocks.size > 2 && at - blocks[1] > 250) blocks.removeFirst()
            val gap = blocks.zipWithNext { a, b -> b - a }.maxOrNull() ?: 0.0
            lows += Low(ManagementFactory.getRuntimeMXBean().uptime / 1000.0, at - lowSince, gap, lag - lagBeforeLow)
            lowSince = Double.NaN
        }
        while (blocks.size > 1000) blocks.removeFirst()
    }

    // wall clock less what the device has played: constant while it keeps up, growing when it starves
    private fun currentLag(): Double = System.nanoTime() / 1e6 - live.playedSeconds() * 1000.0

    /** Takes the lag from now as zero, once the line has filled and playing has settled. */
    fun startLag() {
        lag = Lag(currentLag())
    }

    /** What the window since the last reset saw, and a new window from now. */
    fun reset(): Window {
        val window = Window(minQueued, maxRender, lowSamples, renderSum / maxOf(1, looks))
        minQueued = Double.MAX_VALUE
        maxRender = 0.0
        lowSamples = 0
        renderSum = 0.0
        looks = 0
        return window
    }

    override fun close() {
        running = false
        thread.join()
    }
}

/** Growth of the gap between the wall clock and the device since the line filled, in ms. */
internal class Lag(start: Double) {
    private var baseline = start
    private var previous = start
    @Volatile var clockJumps = 0
        private set
    @Volatile var maxLagMillis = 0.0
        private set

    fun sample(now: Double) {
        val step = now - previous
        // The frame position once jumped by 442 s in a 15 s run on Windows. Step over
        // both the jump and its return, keeping the lag already accumulated.
        if (abs(step) > 1000.0) {
            clockJumps++
            baseline += step
        }
        maxLagMillis = maxOf(maxLagMillis, now - baseline)
        previous = now
    }
}
