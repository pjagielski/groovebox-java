package io.groovebox.live.engine

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.fx.FXMap
import io.groovebox.live.param.KnobNumber
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth

/** What a knob turns: a track's level, a param of its synths or of one of its effects, or a number the script gave a name. */
sealed interface Knob {
    /** The track's gain. */
    data object Gain : Knob

    /** The synth param the script calls [name]. */
    data class Param(val name: String) : Knob

    /** The param the script calls [param] of the effect [effect], on the track or on its notes. */
    data class Effect(val effect: String, val param: String) : Knob

    /** The param the script calls [param] of the effect [effect] over the whole mix, on no track. */
    data class Master(val effect: String, val param: String) : Knob

    /** The number the script made with `knob("[name]", …)`, wherever it went, on whatever track. */
    data class Named(val name: String) : Knob
}

/**
 * A number of the script turned by hand: on [track], [knob] goes [from] one value [to] another. A jam
 * does not know where its numbers are written, so the one meant is told by its name and what it was;
 * a param that is computed, as an LFO is, stays as it is.
 */
data class KnobTurn(val track: String, val knob: Knob, val from: Number, val to: Number) {
    /** [jam] as the script would make it with the number changed: the same notes, one knob turned. */
    fun on(jam: LiveJam): LiveJam = when (knob) {
        is Knob.Master -> jam.copy(master = master(jam.master, knob))
        is Knob.Named -> named(jam)
        else -> jam.copy(tracks = jam.tracks.map { if (it.name == track) on(it) else it })
    }

    private fun on(track: LiveTrack): LiveTrack =
        when (knob) {
            is Knob.Master, is Knob.Named -> track
            Knob.Gain -> if (track.gainKnob == null && track.gain == from.toFloat()) track.copy(gain = to.toFloat()) else track
            is Knob.Param -> track.copy(notes = track.notes.map { note -> params(note) { turned(it, knob.name) } })
            is Knob.Effect -> {
                val turn = { fxs: FXMap -> effect(fxs, knob.effect, knob.param) }
                track.copy(fxs = turn(track.fxs), notes = track.notes.map { effects(it, turn) })
            }
        }

    // a number with a name may have gone anywhere, and more than once
    private fun named(jam: LiveJam) = jam.copy(
        tracks = jam.tracks.map { track ->
            val gain = track.gainKnob?.let(::named)
            track.copy(
                notes = track.notes.map { effects(params(it, ::named), ::named) }, fxs = named(track.fxs),
                gain = gain?.toFloat() ?: track.gain, gainKnob = gain)
        },
        master = named(jam.master),
    )

    // pieces are cut into the notes, so a jam with others is another to play: left as it is, it is not
    // the jam the script then makes, which is sent when the hand has let go
    private fun named(fxs: FXMap): FXMap {
        val turned = fxs.mapValues { (name, fx) -> if (name == EffectNames.CHOP) fx else named(fx.params).let { if (it === fx.params) fx else fx.copy(params = it) } }
        return if (turned.all { (name, fx) -> fx === fxs[name] }) fxs else FXMap(turned)
    }

    private fun named(params: ParamMap): ParamMap {
        val turned = params.mapNotNull { (name, value) ->
            val number = (value as? Value.Fixed)?.value as? KnobNumber ?: return@mapNotNull null
            named(number).takeIf { it !== number }?.let { name to Value.Fixed(it) }
        }
        return if (turned.isEmpty()) params else ParamMap(params.paramMap + turned)
    }

    private fun named(number: KnobNumber) =
        if (number.name == (knob as Knob.Named).name && number.at == from.toDouble()) number.turned(to) else number

    private fun params(note: Note, turn: (ParamMap) -> ParamMap): Note {
        if (note !is Synth) return note
        val turned = turn(note.params)
        return if (turned === note.params) note else note.copy(params = turned)
    }

    private fun effects(note: Note, turn: (FXMap) -> FXMap): Note = when (note) {
        is Synth -> turn(note.fxs).let { if (it === note.fxs) note else note.copy(fxs = it) }
        is Sample -> turn(note.fxs).let { if (it === note.fxs) note else note.copy(fxs = it) }
        is Loop -> turn(note.fxs).let { if (it === note.fxs) note else note.copy(fxs = it) }
        else -> note
    }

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
        // one that came from a knob with a name is that knob's, whatever it stands at
        return if (value.value !is KnobNumber && value.value.toDouble() == from.toDouble()) ParamMap(params.paramMap + (name to Value.Fixed(to))) else params
    }

    companion object {
        /** The filter over the whole mix, which the studio has a pad for as well. */
        val FILTER = Knob.Master("djf", "cutoff")
    }
}
