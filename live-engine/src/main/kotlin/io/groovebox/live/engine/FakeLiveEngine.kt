package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.model.Song
import io.groovebox.session.EngineSource

/**
 * A [LiveEngine] that plays nothing, for the studio and its tests before the bridge exists. It
 * keeps what it is given, so a test can see what was published, and moves its playhead only
 * when told to with [advance].
 */
class FakeLiveEngine : LiveEngine {
    /** Every jam published, oldest first. */
    val published = mutableListOf<LiveJam>()

    /** How many times [takeNow] was asked for. */
    var takenNow = 0
        private set

    override val filter: Double
        get() = MasterPart(newest()).at(beat).filter.let { if (it == MasterSettings.OFF) LiveEngine.FILTER_OFF else it }

    private var beat = 0.0
    private val muted = mutableSetOf<Int>()
    private var revision = Any()

    override var playing = false
        private set

    override fun play() {
        if (!playing) beat = 0.0
        playing = true
    }

    override fun stop() {
        playing = false
    }

    override fun publish(jam: LiveJam) {
        published += jam
        // a new revision on every publish, so the engine page reads the lanes again
        revision = Any()
    }

    override fun turn(change: (LiveJam) -> LiveJam) {
        if (published.isNotEmpty()) published[published.lastIndex] = change(published.last())
    }

    override fun takeNow() {
        takenNow++
    }

    /** Moves the playhead on by [beats], wrapping at the loop's end. */
    fun advance(beats: Double) {
        if (playing) beat = (beat + beats) % newest().lengthBeats
    }

    override fun position(): AudioEngine.Position? {
        if (!playing) return null
        val newest = newest()
        return AudioEngine.Position(Song(newest.bpm, newest.beatsPerBar, emptyList()), beat, newest.lengthBeats, newest.bpm)
    }

    override fun heard(): LiveJam? = if (playing) newest() else null

    override fun live(): AudioEngine.LiveSession? = null

    override val engineSource: EngineSource = object : EngineSource {
        override fun revision() = this@FakeLiveEngine.revision
        override fun lanes() = newest().tracks.size
        override fun laneName(lane: Int) = newest().tracks[lane].name
        override fun laneChannels(lane: Int) = 1
        override fun muted(lane: Int) = lane in muted || newest().tracks[lane].muted
        override fun heard(lane: Int) = !muted(lane)
        override fun setMuted(lane: Int, muted: Boolean) {
            val lanes = this@FakeLiveEngine.muted
            val changed = if (muted) lanes.add(lane) else lanes.remove(lane)
            if (changed) revision = Any()
        }
        override fun masterMuted() = false
    }

    private fun newest() = published.lastOrNull() ?: LiveJam.silent()
}
