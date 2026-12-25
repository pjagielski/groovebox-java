package io.groovebox.live.engine

import io.groovebox.audio.Sample
import io.groovebox.synth.PitchSynth
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.nameWithoutExtension
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min

/**
 * A piece of a [recording] as a note plays it for [beats]. A loop is played from [startBeat] of it,
 * stretched as a tape is, so that its beats are the jam's and its pitch goes with its speed; a sample
 * is played whole, at the speed it has. [boost] is the level over 1, which a note's velocity cannot
 * carry, and [chop] how many times a beat it is gated, or 0.
 */
internal data class Piece(
    val recording: Recording, val beats: Double, val startBeat: Double = 0.0, val boost: Float = 1f, val chop: Float = 0f,
) {
    /** Whether it is a kick, by the name of its file as the kit's names go: `bd_haus` is, a loop is not. */
    val kick: Boolean get() = recording.beats == null && DrumNames.isKick(recording.path.nameWithoutExtension)

    /** The piece at a tempo at which its beats last [frames]. */
    fun render(frames: Int, sampleRate: Int): Sample {
        val (left, right) = recording.audio(sampleRate)
        val beatFrames = frames / beats
        val total = recording.beats
        val rate = if (total == null) 1.0 else left.size / (total * beatFrames)
        val from = if (total == null) 0.0 else startBeat / total * left.size
        val length = if (total == null) left.size else maxOf(1, frames)
        val gain = gain(length, beatFrames, sampleRate, fades = total != null, cutIn = from > 0)
        fun ear(source: FloatArray) = FloatArray(length) { at(source, from + it * rate) * gain[it] }
        return if (left === right) Sample.mono(*ear(left)) else Sample.stereo(ear(left), ear(right))
    }

    // how loud each frame is: the boost, the gate, and for a loop the ends of the piece
    private fun gain(length: Int, beatFrames: Double, sampleRate: Int, fades: Boolean, cutIn: Boolean): FloatArray {
        val out = min(FADE_SECONDS * sampleRate, length / 4.0)
        val edge = EDGE_SECONDS * sampleRate
        var gate = 1.0
        return FloatArray(length) { frame ->
            var level = boost.toDouble()
            if (fades && frame > length - out) level *= (1 - cos(PI * (length - frame) / out)) / 2
            if (cutIn) level *= min(1.0, frame / edge)
            if (chop > 0) {
                val turn = frame / beatFrames * chop
                val open = if (turn - floor(turn) < 0.5) 1.0 else 0.0
                // a millisecond to open and to close, as a gate that steps clicks
                gate = if (open > gate) min(open, gate + 1 / edge) else maxOf(open, gate - 1 / edge)
                level *= gate
            }
            level.toFloat()
        }
    }

    // between frames on the curve through the four around, as SuperCollider's PlayBuf reads; silence past the ends
    private fun at(source: FloatArray, position: Double): Float {
        val first = floor(position).toInt()
        if (first >= source.size) return 0f
        val t = (position - first).toFloat()
        val b = source[first]
        if (t == 0f) return b
        val a = source[maxOf(0, first - 1)]
        val c = if (first + 1 < source.size) source[first + 1] else 0f
        val d = if (first + 2 < source.size) source[first + 2] else 0f
        val slope = (c - a) / 2
        val bend = a - 2.5f * b + 2 * c - d / 2
        val turn = (d - a) / 2 + 1.5f * (b - c)
        return ((turn * t + bend) * t + slope) * t + b
    }

    private companion object {
        /** punkt's sampler faded a loop out over its last fifth of a second. */
        const val FADE_SECONDS = 0.2
        const val EDGE_SECONDS = 0.001
    }
}

/**
 * Plays recordings as the engine plays a synth that renders its notes whole: each different [Piece]
 * is a key of it, in the order they were first played. That gives a recording what a note has, a beat
 * and a velocity, and has it rendered ahead of its loop on the engine's own thread for that. A synth
 * lives as long as its track plays recordings, so a piece that was rendered is not rendered again.
 */
internal class RecordingSynth : PitchSynth {
    private val pieces = CopyOnWriteArrayList<Piece>()

    /** The keys that play [wanted], or null when there is no room left for them all. */
    fun keys(wanted: Set<Piece>): Map<Piece, Int>? {
        val new = wanted.filter { it !in pieces }
        if (pieces.size + new.size > KEYS) return null
        pieces.addAll(new)
        return wanted.associateWith { pieces.indexOf(it) }
    }

    override fun render(midiNote: Int, frameCount: Int, sampleRate: Int): Sample = pieces[midiNote].render(frameCount, sampleRate)

    override fun kicks(midiNote: Int): Boolean = pieces[midiNote].kick

    companion object {
        /** As many as there are MIDI notes. */
        const val KEYS = 128
    }
}
