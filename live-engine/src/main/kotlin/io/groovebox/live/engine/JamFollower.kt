package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.session.EngineSource
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Supplier
import kotlin.math.floor

/**
 * Everything of the live engine but the audio device: the newest jam, compiled, handed to the
 * engine through [jams]; the jam that is heard, whose params set the synths' knobs; the lanes the
 * engine page shows and mutes.
 *
 * A jam's notes are heard from the loop boundary on, and so are its params: the knobs follow the
 * jam whose song the engine says is sounding, so a cutoff changed in the script turns with the
 * notes it came with, not a loop ahead of them. A param computed from the beat, such as an LFO,
 * is set again on every step of the beat as the engine plays. Knobs are records published whole
 * through a volatile field, which the audio thread reads the moment they change.
 *
 * The whole jam is played at [masterGain], which is 1 but where nothing is to be heard, as when the
 * engine is measured on a real device: at 0 everything is rendered all the same.
 *
 * Where the effects over the whole mix stand is told to [master], as they are the session's and not
 * a synth's: each time they change, which for a computed one is as often as [follow] is called.
 *
 * [follow] is called from a timer while playing, everything else from the studio; both may run
 * at once.
 */
class JamFollower(
    private val stepsPerBeat: Int = STEPS_PER_BEAT,
    recordings: Recordings = Recordings(),
    private val masterGain: Float = 1f,
    private val master: (MasterSettings) -> Unit = {},
) {
    private val lock = Any()
    private val bridge = JamBridge(recordings)
    private val pageMuted: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val current = AtomicReference<AudioEngine.Jam>()

    @Volatile
    private var newest: CompiledJam = bridge.compile(LiveJam.silent())
    // read by the studio on every frame, changed only under the lock
    @Volatile
    private var heard: CompiledJam = newest
    private var appliedJam: CompiledJam? = null
    private var appliedStep = Long.MIN_VALUE
    private var appliedMaster: MasterSettings? = null

    // the beat counted from the start of playing: the engine's position is within its loop
    private var loopsBefore = 0.0
    private var lastBeat = 0.0
    private var lastLength = 0.0

    init {
        current.set(jamOf(newest))
    }

    private fun jamOf(compiled: CompiledJam) =
        compiled.jam(::pageMutes).let { AudioEngine.Jam(it.song(), it.synths(), it.channels(), masterGain, it.fills()) }

    /** The engine's jam as it is now, read by the engine on every block. */
    val jams: Supplier<AudioEngine.Jam> = Supplier { current.get() }

    /** The jam that is heard, or was last. */
    val sounding: LiveJam get() = heard.source

    /** Where the effects over the mix would stand if the newest jam began now. */
    fun masterAtStart(): MasterSettings = newest.master.at(0.0)

    /** The newest jam, compiled. */
    val compiled: CompiledJam get() = newest

    /**
     * Makes [jam] the newest, heard from the next loop boundary on. A jam that cannot be played
     * fails here, and the one before it plays on.
     */
    fun publish(jam: LiveJam) {
        synchronized(lock) {
            newest = bridge.compile(jam)
            current.set(jamOf(newest))
        }
    }

    /** The newest jam is heard now, its knobs with it, as the engine is told to take it now. */
    fun takeNow() {
        synchronized(lock) {
            heard = newest
            apply(lastBeat + loopsBefore)
        }
    }

    /**
     * Turns knobs, heard at once and with no new loop: [change] makes of a jam the same jam with
     * other levels and params, as [KnobTurn.on] does, and is given the newest and the one that is
     * heard, which may still be the one before it.
     */
    fun turn(change: (LiveJam) -> LiveJam) {
        synchronized(lock) {
            val before = newest
            newest = before.turned(change(before.source))
            heard = if (heard === before) newest else heard.turned(change(heard.source))
            // a level is in the song itself; for a synth's knob the song stays, and is not compiled again
            if (newest.lanes.map { it.gain } != before.lanes.map { it.gain }) current.set(jamOf(newest))
            apply(lastBeat + loopsBefore)
        }
    }

    /** Playing starts from the first beat of the newest jam, with its knobs. */
    fun started() {
        synchronized(lock) {
            loopsBefore = 0.0
            lastBeat = 0.0
            lastLength = 0.0
            heard = newest
            apply(0.0)
        }
    }

    /**
     * Follows the engine to [position]: the jam it is heard to play becomes the one whose params
     * set the knobs, and a computed param is set again on each new step of the beat.
     */
    fun follow(position: AudioEngine.Position?) {
        if (position == null) return
        synchronized(lock) {
            if (heard !== newest && newest.plays(position.song())) heard = newest
            apply(beatOf(position))
        }
    }

    private fun apply(beat: Double) {
        val step = floor(beat * stepsPerBeat).toLong()
        // the mix's effects glide, and a filter swept in steps of a sixteenth is heard as steps
        if (heard !== appliedJam || heard.master.moves) {
            val now = heard.master.at(beat)
            if (now != appliedMaster) master(now)
            appliedMaster = now
        }
        val moved = heard !== appliedJam || (heard.moves && step != appliedStep)
        if (!moved) return
        heard.applyAt(beat)
        appliedJam = heard
        appliedStep = step
    }

    private fun beatOf(position: AudioEngine.Position): Double {
        // a beat earlier than the last is the loop come round again
        if (position.beat() < lastBeat) loopsBefore += lastLength
        lastBeat = position.beat()
        lastLength = position.lengthBeats()
        return loopsBefore + lastBeat
    }

    private fun pageMutes(lane: String) = lane in pageMuted

    /** The newest jam's tracks as the engine page shows them; a mute is heard at once. */
    val engineSource: EngineSource = object : EngineSource {
        override fun revision(): Any = current.get()
        override fun lanes() = newest.lanes.size
        override fun laneName(lane: Int) = newest.lanes[lane].name
        override fun laneChannels(lane: Int) = newest.lanes[lane].channels
        override fun muted(lane: Int) = newest.lanes[lane].let { it.muted || it.name in pageMuted }
        override fun heard(lane: Int) = !muted(lane)
        override fun masterMuted() = false

        override fun setMuted(lane: Int, muted: Boolean) {
            synchronized(lock) {
                // by name, so the mute holds through the jams the script makes after it
                val name = newest.lanes[lane].name
                if (muted) pageMuted += name else pageMuted -= name
                current.set(jamOf(newest))
            }
        }
    }

    private companion object {
        /**
         * A sixteenth: the plan asked for a beat, but an LFO sweeping a filter in quarter-note
         * stairs is heard as stairs.
         */
        const val STEPS_PER_BEAT = 4
    }
}
