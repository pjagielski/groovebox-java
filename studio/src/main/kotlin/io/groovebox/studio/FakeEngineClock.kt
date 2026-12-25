package io.groovebox.studio

import io.groovebox.live.engine.FakeLiveEngine


/**
 * Moves a [FakeLiveEngine]'s playhead on with the frames, at the tempo it plays, so the studio's
 * clocks run before there is a real engine to keep time. A real engine keeps its own.
 */
class FakeEngineClock(private val engine: FakeLiveEngine) {
    private var last = -1L

    /** Advances the playhead by the time since the last frame, given the frame's [nanos]. */
    fun tick(nanos: Long) {
        val position = engine.position()
        // while stopped the clock only follows the frames, so playing again does not jump ahead
        if (position != null && last >= 0) {
            engine.advance((nanos - last) / 1e9 * position.bpm() / 60)
        }
        last = nanos
    }
}
