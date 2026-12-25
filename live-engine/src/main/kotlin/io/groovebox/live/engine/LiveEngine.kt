package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.session.EngineSource

/**
 * The groovebox engine as the studio plays it: a [LiveJam] published at any time is heard from
 * the next loop boundary on, as in the box, or at once after [takeNow].
 *
 * The scope and the engine page attach their own taps to [live], as they do in the box, so the
 * engine hands out the session rather than a scope and a monitor of its own.
 */
interface LiveEngine : AutoCloseable {
    /** Starts playing the newest jam from its first beat; does nothing while playing. */
    fun play()

    /** Stops playing; the newest jam stays, to play again. */
    fun stop()

    /** Whether the engine is playing. */
    val playing: Boolean

    /** Makes [jam] the newest, heard from the next loop boundary on. */
    fun publish(jam: LiveJam)

    /**
     * Turns knobs of the jams it has, the one heard and those sent since, at once and in the middle of a
     * loop: [change] gives back the jam it is given with other levels and params and nothing else
     * changed, as [KnobTurn.on] does.
     */
    fun turn(change: (LiveJam) -> LiveJam)

    /** Plays the newest jam now rather than at the next boundary. */
    fun takeNow()

    /** Where the playhead is in the loop that sounds, or null while stopped. */
    fun position(): AudioEngine.Position?

    /**
     * The jam that sounds, which is not the newest until its loop begins, or null while stopped. The
     * editor lights up the notes of this one.
     */
    fun heard(): LiveJam?

    /**
     * What went wrong as the engine played, or null while all is well: a computed param that failed on
     * the last beat it was asked for, whose knob stays where it was, or the engine itself, which makes
     * no more sound then and has its session say so.
     */
    val failure: Throwable? get() = null

    /** The session playing, for the scope and the engine page to watch, or null while stopped. */
    fun live(): AudioEngine.LiveSession?

    /**
     * Where the filter over the whole mix stands now, from 0 to 1: a low-pass closing below a half, a
     * high-pass opening above it, and [FILTER_OFF] in the middle. It is the `djf` of the script's
     * `master { }`, which may move by itself; while stopped, where the newest jam begins with it.
     */
    val filter: Double

    /** The jam's tracks as the engine page shows and mutes them. */
    val engineSource: EngineSource

    /** Stops and lets go of the audio device. */
    override fun close() = stop()

    companion object {
        /** The [filter]'s position when it does nothing. */
        const val FILTER_OFF = 0.5
    }
}
