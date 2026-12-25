package io.groovebox.audio

import io.groovebox.live.engine.JamFollower
import io.groovebox.model.Drum

/**
 * The engine's live renderer without a device, block by block, as `AudioEngineLiveTest` drives it:
 * here, so a test of the bridge can hear what it plays. It sits in the engine's package because
 * the renderer is the engine's own; after each block it tells [follower] where the engine is, as
 * the live engine's timer does while playing.
 */
class OfflineEngine(private val follower: JamFollower, val sampleRate: Int = 44_100, private val block: Int = 512) {
    private val engine = AudioEngine(
        SampleBank.from(Drum.entries.associateWith { Sample.mono(0.5f) }), sampleRate, block, 16)
    private val renderer = engine.liveRenderer(follower.jams, false)
    private var frames = 0L

    init {
        follower.started()
    }

    /** Where the engine is, as the device would report it once it has played all that was rendered. */
    fun position(): AudioEngine.Position? = renderer.positionAt(frames)

    /**
     * The left channel of the next [beats] at [bpm], rounded up to whole blocks. When a new loop has been
     * rendered and none of it is heard yet, as while it waits in the output buffer, [unheard] is called.
     */
    fun render(beats: Double, bpm: Double, unheard: () -> Unit = {}): FloatArray {
        val blocks = Math.ceil(beats * 60.0 / bpm * sampleRate / block).toInt()
        val left = FloatArray(blocks * block)
        val mix = FloatArray(block * 2)
        for (b in 0 until blocks) {
            val before = renderer.positionAt(frames + block)?.song()
            renderer.renderNext(mix)
            if (renderer.positionAt(frames + block)?.song() !== before) unheard()
            for (frame in 0 until block) left[b * block + frame] = mix[frame * 2]
            frames += block
            follower.follow(position())
        }
        return left
    }

    /** Takes the newest jam now, as the session would. */
    fun takeNow() {
        follower.takeNow()
        renderer.takeNow()
    }
}
