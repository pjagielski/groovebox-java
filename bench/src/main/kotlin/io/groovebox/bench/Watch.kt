package io.groovebox.bench

import io.groovebox.audio.AudioEngine
import kotlin.math.abs

/**
 * Watches a playing session's output line from a thread of its own, once a millisecond: how
 * little the device had queued at worst, the longest a block took to render, and whether the
 * device fell behind the wall clock, which is what an audible dropout is. The queue and the render
 * time are kept per window, from one [reset] to the next; the lag since [startLag].
 */
class Watch(private val live: AudioEngine.LiveSession) : AutoCloseable {
    /** What one window saw: the lowest queue, the longest block, and how often less than a block was queued. */
    data class Window(val minQueuedMillis: Double, val maxRenderMillis: Double, val lowSamples: Int)

    @Volatile private var running = true
    @Volatile private var minQueued = Double.MAX_VALUE
    @Volatile private var maxRender = 0.0
    @Volatile private var lowSamples = 0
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
            lag?.sample(currentLag())
            Thread.sleep(1)
        }
    }

    // wall clock less what the device has played: constant while it keeps up, growing when it starves
    private fun currentLag(): Double = System.nanoTime() / 1e6 - live.playedSeconds() * 1000.0

    /** Takes the lag from now as zero, once the line has filled and playing has settled. */
    fun startLag() {
        lag = Lag(currentLag())
    }

    /** What the window since the last reset saw, and a new window from now. */
    fun reset(): Window {
        val window = Window(minQueued, maxRender, lowSamples)
        minQueued = Double.MAX_VALUE
        maxRender = 0.0
        lowSamples = 0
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
