package io.groovebox.live.fx

import io.groovebox.live.param.Computable
import io.groovebox.live.param.Const

// The effects by name, on each note of a pattern: `.lpf(800)`, `.dist(1.2)`. Each comes with a
// fixed number or a computed one (an LFO), for a sequence of notes and for a list of them. The
// names and params are punkt's; what each sounds like is the engine's to decide.

/**
 * Cuts each note into [chop] pieces per beat. punkt passed the track's config along to give the
 * effect the length of a beat in seconds; the engine knows its own tempo, so the effect carries
 * only the count.
 */
fun <T : WithFX<T>> T.chop(chop: Number) = this.addFxN("chop", "chop" to chop)

@JvmName("seqChop") fun <T : WithFX<T>> Sequence<T>.chop(chop: Number) = this.map { it.chop(chop) }
@JvmName("seqChopSeq") fun <T : WithFX<T>> Sequence<T>.chop(chop: Sequence<Number>) =
    this.zip(chop).map { (it, value) -> it.chop(value) }

@JvmName("listChop") fun <T : WithFX<T>> List<Sequence<T>>.chop(chop: Number) = this.map { it.chop(chop) }

@JvmName("seqHpfN") fun <T : WithFX<T>> Sequence<T>.hpf(cutoff: Number) = this.map { it.addFxN("hpf", "cutoff" to cutoff) }
@JvmName("seqHpfL") fun <T : WithFX<T>> Sequence<T>.hpf(cutoff: Computable) = this.map { it.addFxC("hpf", "cutoff" to cutoff) }

@JvmName("listHpfN") fun <T : WithFX<T>> List<Sequence<T>>.hpf(cutoff: Number) = this.map { it.hpf(cutoff) }
@JvmName("listHpfL") fun <T : WithFX<T>> List<Sequence<T>>.hpf(cutoff: Computable) = this.map { it.hpf(cutoff) }

@JvmName("seqLpfN") fun <T : WithFX<T>> Sequence<T>.lpf(cutoff: Number, res: Number = 0.5) = this.map { it.addFxN("lpf", "cutoff" to cutoff, "res" to res) }
@JvmName("seqLpfL") fun <T : WithFX<T>> Sequence<T>.lpf(cutoff: Computable, res: Computable = Const(0.5)) = this.map { it.addFxC("lpf", "cutoff" to cutoff, "res" to res) }

@JvmName("listLpfN") fun <T : WithFX<T>> List<Sequence<T>>.lpf(cutoff: Number, res: Number = 0.5) = this.map { it.lpf(cutoff, res) }
@JvmName("listLpfL") fun <T : WithFX<T>> List<Sequence<T>>.lpf(cutoff: Computable, res: Computable = Const(0.5)) = this.map { it.lpf(cutoff, res) }

@JvmName("seqDjfN") fun <T : WithFX<T>> Sequence<T>.djf(cutoff: Number) = this.map { it.addFxN("djf", "cutoff" to cutoff) }
@JvmName("seqDjfL") fun <T : WithFX<T>> Sequence<T>.djf(cutoff: Computable) = this.map { it.addFxC("djf", "cutoff" to cutoff) }

@JvmName("listDjfN") fun <T : WithFX<T>> List<Sequence<T>>.djf(cutoff: Number) = this.map { it.djf(cutoff) }
@JvmName("listDjfL") fun <T : WithFX<T>> List<Sequence<T>>.djf(cutoff: Computable) = this.map { it.djf(cutoff) }

@JvmName("seqSquizN") fun <T : WithFX<T>> Sequence<T>.squiz(ratio: Number) = this.map { it.addFxN("squiz", "ratio" to ratio) }
@JvmName("seqSquizL") fun <T : WithFX<T>> Sequence<T>.squiz(ratio: Computable) = this.map { it.addFxC("squiz", "ratio" to ratio) }

@JvmName("listSquizN") fun <T : WithFX<T>> List<Sequence<T>>.squiz(ratio: Number) = this.map { it.squiz(ratio) }
@JvmName("listSquizL") fun <T : WithFX<T>> List<Sequence<T>>.squiz(ratio: Computable) = this.map { it.squiz(ratio) }

@JvmName("seqWaveDistN") fun <T : WithFX<T>> Sequence<T>.waveDist(shape: Number) = this.map { it.addFxN("waveDist", "shape" to shape) }
@JvmName("seqWaveDistL") fun <T : WithFX<T>> Sequence<T>.waveDist(shape: Computable) = this.map { it.addFxC("waveDist", "shape" to shape) }

@JvmName("listWaveDistN") fun <T : WithFX<T>> List<Sequence<T>>.waveDist(shape: Number) = this.map { it.waveDist(shape) }
@JvmName("listWaveDistL") fun <T : WithFX<T>> List<Sequence<T>>.waveDist(shape: Computable) = this.map { it.waveDist(shape) }

@JvmName("seqDistN") fun <T : WithFX<T>> Sequence<T>.dist(drive: Number) = this.map { it.addFxN("dist", "drive" to drive) }
@JvmName("seqDistL") fun <T : WithFX<T>> Sequence<T>.dist(drive: Computable) = this.map { it.addFxC("dist", "drive" to drive) }

@JvmName("listDistN") fun <T : WithFX<T>> List<Sequence<T>>.dist(drive: Number) = this.map { it.dist(drive) }
@JvmName("listDistL") fun <T : WithFX<T>> List<Sequence<T>>.dist(drive: Computable) = this.map { it.dist(drive) }

@JvmName("seqKrushN") fun <T : WithFX<T>> Sequence<T>.krush(bits: Number, crush: Number, amp: Number = 1.0, sus: Number = 1.0) =
    this.map { it.addFxN("krush", "bits" to bits, "crush" to crush, "amp" to amp, "sus" to sus) }
@JvmName("seqKrushL") fun <T : WithFX<T>> Sequence<T>.krush(bits: Computable, crush: Computable, amp: Computable = Const(1.0), sus: Computable = Const(1.0)) =
    this.map { it.addFxC("krush", "bits" to bits, "crush" to crush, "amp" to amp, "sus" to sus) }

@JvmName("listKrushN") fun <T : WithFX<T>> List<Sequence<T>>.krush(bits: Number, crush: Number, amp: Number = 1.0, sus: Number = 1.0) =
    this.map { it.krush(bits, crush, amp, sus) }
@JvmName("listKrushL") fun <T : WithFX<T>> List<Sequence<T>>.krush(bits: Computable, crush: Computable, amp: Computable = Const(1.0), sus: Computable = Const(1.0)) =
    this.map { it.krush(bits, crush, amp, sus) }
