package io.groovebox.live.param

import kotlin.math.PI
import kotlin.math.sin

/**
 * A sine between [min] and [max] for a param: it starts in the middle at [startBeat], reaches
 * [max] [length] beats later, and goes round once every four lengths.
 */
data class LFO(val min: Double, val max: Double, val length: Double = 1.0, val startBeat: Double = 0.0) : Computable {

    constructor(min: Number, max: Number, length: Number, startBeat: Number = 0.0) :
            this(min.toDouble(), max.toDouble(), length.toDouble(), startBeat.toDouble())

    init {
        // it would go round in no time at all, which is no number on any beat
        require(length != 0.0) { "An LFO takes some beats to reach its top, and this one has a length of 0" }
    }

    override fun compute(beat: Double): Number {
        val scale = (max - min) / 2
        val offset = min + scale
        return (sin(PI / 2 * 1.0 / length * (beat - startBeat)) * scale) + offset
    }
}
