package io.groovebox.live.engine

import io.groovebox.live.LiveJam
import io.groovebox.live.fx.FXMap
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth

/** What of a track a knob turns: its level, a param of its synths, or a param of one of its effects. */
sealed interface Knob {
    /** The track's gain. */
    data object Gain : Knob

    /** The synth param the script calls [name]. */
    data class Param(val name: String) : Knob

    /** The param the script calls [param] of the effect [effect], on the track or on its notes. */
    data class Effect(val effect: String, val param: String) : Knob

    /** The param the script calls [param] of the effect [effect] over the whole mix, on no track. */
    data class Master(val effect: String, val param: String) : Knob
}

/**
 * A number of the script turned by hand: on [track], [knob] goes [from] one value [to] another. A jam
 * does not know where its numbers are written, so the one meant is told by its name and what it was;
 * a param that is computed, as an LFO is, stays as it is.
 */
data class KnobTurn(val track: String, val knob: Knob, val from: Number, val to: Number) {
    /** [jam] as the script would make it with the number changed: the same notes, one knob turned. */
    fun on(jam: LiveJam): LiveJam = if (knob is Knob.Master) jam.copy(master = master(jam.master, knob)) else jam.copy(tracks = jam.tracks.map { track ->
        if (track.name != this.track) return@map track
        when (knob) {
            is Knob.Master -> track
            Knob.Gain -> if (track.gain == from.toFloat()) track.copy(gain = to.toFloat()) else track
            is Knob.Param -> track.copy(notes = track.notes.map(::params))
            is Knob.Effect -> track.copy(fxs = effects(track.fxs, knob), notes = track.notes.map { effects(it, knob) })
        }
    })

    private fun params(note: Note): Note {
        if (note !is Synth) return note
        val turned = turned(note.params, (knob as Knob.Param).name)
        return if (turned === note.params) note else note.copy(params = turned)
    }

    private fun effects(note: Note, knob: Knob.Effect): Note = when (note) {
        is Synth -> effects(note.fxs, knob).let { if (it === note.fxs) note else note.copy(fxs = it) }
        is Sample -> effects(note.fxs, knob).let { if (it === note.fxs) note else note.copy(fxs = it) }
        is Loop -> effects(note.fxs, knob).let { if (it === note.fxs) note else note.copy(fxs = it) }
        else -> note
    }

    private fun effects(fxs: FXMap, knob: Knob.Effect) = effect(fxs, knob.effect, knob.param)

    // a filter that the hand has only now put into the script was there before, wide open
    private fun master(fxs: FXMap, knob: Knob.Master): FXMap =
        if (knob == FILTER && knob.effect !in fxs && from.toDouble() == LiveEngine.FILTER_OFF)
            fxs.withFX(knob.effect, knob.param to Value.Fixed(to))
        else effect(fxs, knob.effect, knob.param)

    private fun effect(fxs: FXMap, name: String, param: String): FXMap {
        val fx = fxs.fxMap[name] ?: return fxs
        val turned = turned(fx.params, param)
        return if (turned === fx.params) fxs else FXMap(fxs.fxMap + (name to fx.copy(params = turned)))
    }

    private fun turned(params: ParamMap, name: String): ParamMap {
        val value = params.paramMap[name] as? Value.Fixed ?: return params
        return if (value.value.toDouble() == from.toDouble()) ParamMap(params.paramMap + (name to Value.Fixed(to))) else params
    }

    companion object {
        /** The filter over the whole mix, which the studio has a pad for as well. */
        val FILTER = Knob.Master("djf", "cutoff")
    }
}
