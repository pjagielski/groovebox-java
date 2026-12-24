package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.SampleBank
import io.groovebox.live.LiveJam
import io.groovebox.session.EngineSource
import io.groovebox.session.Playback
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The [LiveEngine] on the groovebox's own engine: a [LiveJam] becomes the engine's jam through a
 * [JamFollower], and [Playback] plays it on the audio device, as it plays the box's. While playing,
 * a timer follows the engine's position, so the knobs follow the jam that is heard and an LFO
 * turns them on every step of the beat.
 *
 * At a [masterGain] of 0 it plays to the device and nothing is heard, for the bench.
 *
 * Its methods are the studio's to call from one thread.
 */
class GrooveboxLiveEngine(
    engine: AudioEngine = AudioEngine(defaultKit()),
    outputBuffer: AudioEngine.OutputBuffer = AudioEngine.DEFAULT_OUTPUT_BUFFER,
    masterGain: Float = 1f,
) : LiveEngine {
    private val follower = JamFollower(masterGain = masterGain)
    private val playback = Playback(engine, follower.jams).also { it.setOutputBuffer(outputBuffer) }
    private val timer = Executors.newSingleThreadScheduledExecutor(
        Thread.ofPlatform().name("live-params").daemon().factory())
    private var following: ScheduledFuture<*>? = null

    // read by the timer, so always the session as it is now
    @Volatile
    private var session: AudioEngine.LiveSession? = null

    /**
     * Why the knobs last could not be set as the engine played — a computed param that threw —
     * or null. The timer goes on, so one bad beat does not stop an LFO for good.
     */
    @Volatile
    var paramFailure: Throwable? = null
        private set

    override var filter = LiveEngine.FILTER_OFF
        set(position) {
            field = position.coerceIn(0.0, 1.0)
            session?.let(::filterOn)
        }

    // off is off, and not a filter open all the way
    private fun filterOn(session: AudioEngine.LiveSession) =
        session.performance().filter(if (filter == LiveEngine.FILTER_OFF) -1.0 else filter)

    override val playing: Boolean get() = playback.playing()

    /**
     * Opens the audio device now, playing silence, so the first [play] is heard at once rather
     * than after the device wakes. Throws if the device cannot be had; [play] tries again.
     */
    fun warm() = playback.warm()

    override fun play() {
        if (playing) return
        follower.started()
        // before the first beat, which would be heard without it
        filterOn(playback.listening())
        playback.play()
        val started = playback.live()
        session = started
        following = timer.scheduleAtFixedRate({ follow(started) }, 0, FOLLOW_MILLIS, TimeUnit.MILLISECONDS)
    }

    private fun follow(started: AudioEngine.LiveSession) {
        try {
            follower.follow(started.position())
        } catch (failed: RuntimeException) {
            paramFailure = failed
        }
    }

    override fun stop() {
        following?.cancel(false)
        following = null
        val stopped = session
        session = null
        playback.stop()
        // stopping lets go of every effect, and the last notes would ring out bright under a closed filter
        stopped?.let(::filterOn)
    }

    override fun publish(jam: LiveJam) = follower.publish(jam)

    override fun turn(change: (LiveJam) -> LiveJam) = follower.turn(change)

    override fun takeNow() {
        follower.takeNow()
        playback.takeNow()
    }

    override fun position(): AudioEngine.Position? = session?.position()

    override fun heard(): LiveJam? = if (session == null) null else follower.sounding

    override fun live(): AudioEngine.LiveSession? = session

    override val engineSource: EngineSource get() = follower.engineSource

    override fun close() {
        stop()
        playback.close()
        timer.shutdownNow()
    }

    companion object {
        // a few times a sixteenth even at a fast tempo, and nothing to the timer's thread
        private const val FOLLOW_MILLIS = 5L

        /**
         * The box's kit: a drum's file from `samples` where there is one, as the box looks for them,
         * and the drum synthesized where there is not.
         */
        fun defaultKit(): SampleBank = SampleBank.load(Path.of("samples"), AudioEngine.DEFAULT_SAMPLE_RATE)
    }
}
