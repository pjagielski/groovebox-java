package io.groovebox.studio

import io.groovebox.live.LiveJam
import io.groovebox.live.pattern.DrumVoice
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import kotlin.math.floor

/**
 * What the studio's screen shows of one track of the jam, as the box's screen shows one of its
 * tracks: a drum track as a row of steps for each drum, a melody as a piano roll. It is worked
 * out from the jam the script made, once for each evaluation, and drawn a bar at a time by
 * [TrackScreen].
 */
sealed interface TrackPreview {
    /** The track's name, as the script gave it, and what its chip says. */
    val name: String

    /** Whether the script muted the track. */
    val muted: Boolean

    /** How many bars the jam's loop has, the last one perhaps short. */
    val bars: Int

    /** Beats in a bar of the jam. */
    val beatsPerBar: Int

    /** The bar of the script's loop that [beat] falls in, counted from the start of playing. */
    fun barAt(beat: Double): Int = floor(beat / beatsPerBar + EPSILON).toInt()

    /** The sixteenths of a bar, the steps the screen draws. */
    val steps: Int get() = beatsPerBar * STEPS_PER_BEAT

    companion object {
        /** Steps in a beat: the box's pads are sixteenths. */
        const val STEPS_PER_BEAT = 4
        internal const val EPSILON = 1e-6
    }
}

/** A drum track: its drums, each a row of hits. */
data class DrumPreview(
    override val name: String,
    val rows: List<DrumRow>,
    override val muted: Boolean,
    override val bars: Int,
    override val beatsPerBar: Int,
) : TrackPreview

/** One drum of a drum track, by the name the script gave it, and where it is hit how hard. */
data class DrumRow(val name: String, val hits: List<Hit>) {
    /** A hit at [beat] of the loop, [amp] from 0 to 1. */
    data class Hit(val beat: Double, val amp: Float)

    /**
     * How hard each step of [bar] is hit, 0 for a step with no hit: the hardest of the hits that
     * start in it, so a hit played a little late is still on its step.
     */
    fun steps(bar: Int, beatsPerBar: Int): FloatArray {
        val steps = FloatArray(beatsPerBar * TrackPreview.STEPS_PER_BEAT)
        val start = bar * beatsPerBar.toDouble()
        for (hit in hits) {
            val step = floor((hit.beat - start) * TrackPreview.STEPS_PER_BEAT + TrackPreview.EPSILON).toInt()
            if (step in steps.indices) steps[step] = maxOf(steps[step], hit.amp.coerceAtLeast(MIN_AMP))
        }
        return steps
    }

    private companion object {
        // a hit the script wrote at no amp at all is still drawn, faintly
        const val MIN_AMP = 0.01f
    }
}

/** A melody: its notes, whose pitch may change from bar to bar. */
data class MelodyPreview(
    override val name: String,
    val notes: List<MelodyNote>,
    override val muted: Boolean,
    override val bars: Int,
    override val beatsPerBar: Int,
) : TrackPreview {
    /**
     * The pitches the piano roll spans, the lowest and the highest the melody ever plays, and at
     * least an octave, so a line of two notes is not drawn as two slabs; the box's range.
     */
    val range: IntRange = run {
        val pitches = notes.flatMap { it.pitches }
        var low = pitches.minOrNull() ?: 48
        var high = pitches.maxOrNull() ?: 60
        while (high - low < 12) {
            high++
            if (high - low < 12) low--
        }
        low..high
    }

    /** The notes that sound in [bar] of the loop, as many as start in it or ring into it. */
    fun inBar(bar: Int): List<MelodyNote> {
        val from = bar * beatsPerBar.toDouble()
        val to = from + beatsPerBar
        return notes.filter { it.beat < to && it.beat + it.length > from }
    }
}

/** A note of a melody: when, for how long, how loud, and its pitch in each bar, taken in turn. */
data class MelodyNote(val beat: Double, val length: Double, val pitches: List<Int>, val amp: Float) {
    /** The pitch the note plays in [bar], counted from the start of playing. */
    fun pitch(bar: Int): Int = pitches[Math.floorMod(bar, pitches.size)]
}

/** The previews of a jam's tracks. */
object TrackPreviews {
    /**
     * A preview for each track of [jam], in its order: a drum track for its samples, a melody for
     * its synths. A track with both has both, the melody under the track's name with `· synth`
     * after it; a track with neither is an empty piano roll, as the engine page shows it a lane.
     */
    fun of(jam: LiveJam): List<TrackPreview> {
        val bars = Math.ceil(jam.lengthBeats / jam.beatsPerBar - TrackPreview.EPSILON).toInt().coerceAtLeast(1)
        return jam.tracks.flatMap { track ->
            val samples = track.notes.filterIsInstance<Sample>()
            val synths = track.notes.filterIsInstance<Synth>()
            val previews = mutableListOf<TrackPreview>()
            if (samples.isNotEmpty()) previews += DrumPreview(track.name, rows(samples), track.muted, bars, jam.beatsPerBar)
            if (synths.isNotEmpty() || samples.isEmpty()) {
                val name = if (samples.isEmpty()) track.name else "${track.name} · synth"
                val notes = synths.map { MelodyNote(it.beat, it.duration, it.midinote.values, it.amp) }
                previews += MelodyPreview(name, notes, track.muted, bars, jam.beatsPerBar)
            }
            previews
        }
    }

    // the box's drums in the order of its kit, then any other sample by name
    private fun rows(samples: List<Sample>): List<DrumRow> =
        samples.groupBy { it.name }
            .map { (name, hits) -> DrumRow(name, hits.map { DrumRow.Hit(it.beat, it.amp) }) }
            .sortedWith(compareBy({ DrumVoice.of(it.name)?.ordinal ?: Int.MAX_VALUE }, { it.name }))
}
