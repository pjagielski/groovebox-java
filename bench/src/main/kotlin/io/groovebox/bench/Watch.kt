package io.groovebox.bench

import io.groovebox.audio.AudioEngine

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
    @Volatile private var lag0 = Double.NaN
    private var previousLag = Double.NaN

    /** How often the device's clock jumped and was stepped over rather than counted as lag. */
    @Volatile var clockJumps = 0
        private set

    /** How far the device has fallen behind the wall clock since [startLag], at worst, in ms. */
    @Volatile var maxLagMillis = 0.0
        private set

    // less than a block queued means the next one has to be ready within a block's time
    private val blockMillis = AudioEngine.DEFAULT_BLOCK_SIZE * 1000.0 / AudioEngine.DEFAULT_SAMPLE_RATE

    private val thread = Thread.ofPlatform().name("watch").daemon().start {
        while (running) {
            val d = live.diagnostics()
            if (d.queuedMillis() < minQueued) minQueued = d.queuedMillis()
            if (d.renderMillis() > maxRender) maxRender = d.renderMillis()
            if (d.queuedMillis() < blockMillis) lowSamples++
            val now = lag()
            if (!lag0.isNaN()) {
                if (now - previousLag > CLOCK_JUMP_MILLIS) {
                    // the device's frame position leapt (seen once on Windows: 442 s in a 15 s
                    // run, with sound queued all along); no stall is that long between two looks
                    // a millisecond apart, so it is counted and stepped over, not taken as lag
                    clockJumps++
                    lag0 += now - previousLag
                }
                maxLagMillis = maxOf(maxLagMillis, now - lag0)
            }
            previousLag = now
            Thread.sleep(1)
        }
    }

    // wall clock less what the device has played: constant while it keeps up, growing when it starves
    private fun lag(): Double = System.nanoTime() / 1e6 - live.playedSeconds() * 1000.0

    /** Takes the lag from now as zero, once the line has filled and playing has settled. */
    fun startLag() {
        lag0 = lag()
    }

    /** What the window since the last reset saw, and a new window from now. */
    fun reset(): Window {
        val window = Window(minQueued, maxRender, lowSamples)
        minQueued = Double.MAX_VALUE
        maxRender = 0.0
        lowSamples = 0
        return window
    }

    private companion object {
        /** More lag gained between two looks than any real stall could, ending a run in silence. */
        const val CLOCK_JUMP_MILLIS = 1000.0
    }

    override fun close() {
        running = false
        thread.join()
    }
}
