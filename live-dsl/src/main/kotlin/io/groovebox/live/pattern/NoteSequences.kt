package io.groovebox.live.pattern

import io.groovebox.live.fx.WithFX
import io.groovebox.live.param.Computable

// What a pattern of notes is dressed in once it has its sound: params, effects, a track, a level.
// Each comes for a sequence of notes and, where punkt had it, for a list of sequences, which is
// what a chord phrase or a few patterns at once give. JvmName tells the overloads apart, since
// the JVM erases the sequence's type.

@JvmName("seqSynthParamsN") fun Sequence<Synth>.params(vararg params: Pair<String, Number>) = this.map { it.addParamsN(*params) }
@JvmName("seqSynthParamsL") fun Sequence<Synth>.params(vararg params: Pair<String, Computable>) = this.map { it.addParamsL(*params) }
@JvmName("seqSynthParamSeq") fun Sequence<Synth>.param(params: Pair<String, Sequence<Number>>) =
    this.zip(params.second).map { (it, pval) -> it.addParamsN(params.first to pval) }

@JvmName("listFx") fun <T : WithFX<T>> List<Sequence<T>>.fx(name: String) = this.map { it.fx(name) }
@JvmName("listFxN") fun <T : WithFX<T>> List<Sequence<T>>.fx(name: String, vararg params: Pair<String, Number>) = this.map { it.fx(name, *params) }
@JvmName("listFxF") fun <T : WithFX<T>> List<Sequence<T>>.fx(name: String, vararg params: Pair<String, Computable>) = this.map { it.fx(name, *params) }

@JvmName("seqFx") fun <T : WithFX<T>> Sequence<T>.fx(name: String) = this.map { it.addFxN(name) }
@JvmName("seqFxN") fun <T : WithFX<T>> Sequence<T>.fx(name: String, vararg params: Pair<String, Number>) = this.map { it.addFxN(name, *params) }
@JvmName("seqFxL") fun <T : WithFX<T>> Sequence<T>.fx(name: String, vararg params: Pair<String, Computable>) = this.map { it.addFxC(name, *params) }

/** The effect on each note with the next value of [param]'s sequence. */
@JvmName("fxNSeq") fun <T : WithFX<T>> Sequence<T>.fx(name: String, param: Pair<String, Sequence<Number>>) =
    this.zip(param.second).map { (smp, value) -> smp.addFxN(name, param.first to value) }

/** The effect on each note with the next value of [param]'s list, which ends the pattern when it runs out. */
@JvmName("fxNList") fun <T : WithFX<T>> Sequence<T>.fx(name: String, param: Pair<String, List<Number>>) =
    this.fx(name, param.first to param.second.asSequence())

@JvmName("seqSynthTrack") fun Sequence<Synth>.track(track: Int) = this.map { it.copy(track = track) }
@JvmName("listSynthTrack") fun List<Sequence<Synth>>.track(track: Int) = this.map { it.track(track) }
@JvmName("seqSampleTrack") fun Sequence<Sample>.track(track: Int) = this.map { it.copy(track = track) }
@JvmName("listSampleTrack") fun List<Sequence<Sample>>.track(track: Int) = this.map { it.track(track) }
@JvmName("seqLoopTrack") fun Sequence<Loop>.track(track: Int) = this.map { it.copy(track = track) }
@JvmName("listLoopTrack") fun List<Sequence<Loop>>.track(track: Int) = this.map { it.track(track) }

@JvmName("seqSynthAmp") fun Sequence<Synth>.amp(amp: Number) = this.map { it.copy(amp = amp.toFloat()) }
@JvmName("listSynthAmp") fun List<Sequence<Synth>>.amp(amp: Number) = this.map { it.amp(amp) }
@JvmName("seqSampleAmp") fun Sequence<Sample>.amp(amp: Number) = this.map { it.copy(amp = amp.toFloat()) }
@JvmName("listSampleAmp") fun List<Sequence<Sample>>.amp(amp: Number) = this.map { it.amp(amp) }
@JvmName("seqLoopAmp") fun Sequence<Loop>.amp(amp: Number) = this.map { it.copy(amp = amp.toFloat()) }
@JvmName("listLoopAmp") fun List<Sequence<Loop>>.amp(amp: Number) = this.map { it.amp(amp) }

@JvmName("seqSynthAmpSeq") fun Sequence<Synth>.amp(amps: Sequence<Number>) =
    this.zip(amps.placed()).map { (it, amp) -> it.copy(amp = amp.first.toFloat(), written = it.written + amp.second) }
@JvmName("seqSampleAmpSeq") fun Sequence<Sample>.amp(amps: Sequence<Number>) =
    this.zip(amps.placed()).map { (it, amp) -> it.copy(amp = amp.first.toFloat(), written = it.written + amp.second) }
@JvmName("seqLoopAmpSeq") fun Sequence<Loop>.amp(amps: Sequence<Number>) =
    this.zip(amps.placed()).map { (it, amp) -> it.copy(amp = amp.first.toFloat(), written = it.written + amp.second) }
@JvmName("seqLoopStartbeatSeq") fun Sequence<Loop>.startBeat(beats: Sequence<Number>) =
    this.zip(beats).map { (it, beat) -> it.copy(startBeat = beat.toFloat()) }

/** Nothing: a pattern is silenced by adding `.mute()` and brought back by deleting it. */
fun <T : Note> Sequence<T>.mute() = emptySequence<T>()

/** Nothing, for a chord phrase or a list of patterns. */
fun <T : Note> List<Sequence<T>>.mute() = emptySequence<T>()
