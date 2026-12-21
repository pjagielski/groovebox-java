package io.groovebox.live.engine

import io.groovebox.synth.ChannelFilter
import io.groovebox.synth.EffectParams
import io.groovebox.synth.SynthParams
import io.groovebox.synth.Waveform

/**
 * A synth param by the name a script gives it, turned onto the box's knobs. Both the box's names
 * (`resonance`, `release`) and punkt's (`res`, `rel`, `start`, `dec`) are taken, so punkt's
 * examples play. Every change goes through a `with…` method of [SynthParams], which keeps its
 * derived fields in step.
 */
object SynthParamNames {
    private val setters: Map<String, (SynthParams, Float) -> SynthParams> = mapOf(
        "cutoff" to { p, v -> p.withCutoff(v) },
        "resonance" to { p, v -> p.withResonance(v) },
        "res" to { p, v -> p.withResonance(v) },
        // punkt's `start` is where its filter envelope starts from: here, how far the envelope sweeps
        "start" to { p, v -> p.withFilterEnvAmount(v) },
        "envAmount" to { p, v -> p.withFilterEnvAmount(v) },
        "drive" to { p, v -> p.withDrive(v) },
        "sub" to { p, v -> p.withSub(v) },
        "detune" to { p, v -> p.withDetune(v) },
        "voices" to { p, v -> p.withVoices(Math.round(v)) },
        "wave" to { p, v -> p.withWaveform(waveform(v)) },
        "vibrato" to { p, v -> p.withVibrato(v) },
        "vibratoRate" to { p, v -> p.withVibratoRate(v) },
        "motion" to { p, v -> p.withMotion(v) },
        "keyTrack" to { p, v -> p.withKeyTrack(v) },
        "attack" to { p, v -> p.withAmplitudeEnvelope(v, p.decaySeconds(), p.sustainLevel(), p.releaseSeconds()) },
        "decay" to { p, v -> p.withAmplitudeEnvelope(p.attackSeconds(), v, p.sustainLevel(), p.releaseSeconds()) },
        "dec" to { p, v -> p.withAmplitudeEnvelope(p.attackSeconds(), v, p.sustainLevel(), p.releaseSeconds()) },
        "sustain" to { p, v -> p.withSustain(v) },
        "sus" to { p, v -> p.withSustain(v) },
        "release" to { p, v -> p.withRelease(v) },
        "rel" to { p, v -> p.withRelease(v) },
    )

    /** Every name a script may use, in order. */
    fun known(): List<String> = setters.keys.sorted()

    /** [params] with the knob [name] names set to [value]; an unknown name fails with the names there are. */
    fun apply(params: SynthParams, name: String, value: Float): SynthParams {
        val setter = setters[name] ?: throw IllegalArgumentException("Unknown synth param \"$name\", expected one of ${known()}")
        return setter(params, value)
    }

    // punkt's tb303 counts its waves from 0, a saw, as the box's list does
    private fun waveform(value: Float) = Waveform.entries[Math.round(value).coerceIn(0, Waveform.entries.size - 1)]
}

/**
 * A track's effects by the names a script gives them, turned onto the knobs of its channel. Each
 * effect takes its params by name and leaves out what it is not given at a value that is heard:
 * `delay()` alone is an echo, not a delay at mix zero.
 */
object EffectNames {
    private class Effect(val params: Set<String>, val apply: (EffectParams, Values) -> EffectParams)

    /** An effect's params as a script set them, with what to use for those it did not. */
    class Values(private val values: Map<String, Float>, private val bpm: Double) {
        /** The first of [names] set, or [default]. */
        fun get(vararg names: String, default: Float): Float = names.firstNotNullOfOrNull { values[it] } ?: default

        /** [beats] at the jam's tempo, in milliseconds. */
        fun millis(beats: Float): Float = (beats * 60_000.0 / bpm).toFloat()
    }

    private val effects: Map<String, Effect> = mapOf(
        "lpf" to Effect(setOf("cutoff", "res", "resonance")) { e, v ->
            e.filtered(ChannelFilter.TWO_POLE, v.get("cutoff", default = 1200f), v.get("res", "resonance", default = 0.2f))
        },
        "ladder" to Effect(setOf("cutoff", "res", "resonance")) { e, v ->
            e.filtered(ChannelFilter.LADDER, v.get("cutoff", default = 1200f), v.get("res", "resonance", default = 0.2f))
        },
        "dist" to Effect(setOf("drive", "trim")) { e, v ->
            e.driven(e.shape(), v.get("drive", default = 0.5f), v.get("trim", default = e.outputTrim()))
        },
        // punkt's echo is the feedback and its echotime a number of beats
        "delay" to Effect(setOf("mix", "level", "echo", "feedback", "echotime", "beats", "tone")) { e, v ->
            e.withDelayMix(v.get("mix", "level", default = 0.3f))
                .withDelayFeedback(v.get("echo", "feedback", default = 0.4f))
                .withDelayMillis(v.millis(v.get("echotime", "beats", default = 0.75f)))
                .withDelayTone(v.get("tone", default = e.delayTone()))
        },
        "reverb" to Effect(setOf("mix", "room", "size", "damp", "damping")) { e, v ->
            e.withReverbMix(v.get("mix", default = 0.3f))
                .withReverbSize(v.get("room", "size", default = e.reverbSize()))
                .withReverbDamping(v.get("damp", "damping", default = e.reverbDamping()))
        },
        "krush" to Effect(setOf("crush")) { e, v -> e.withCrush(v.get("crush", default = 0.5f)) },
        "crush" to Effect(setOf("crush")) { e, v -> e.withCrush(v.get("crush", default = 0.5f)) },
        "duck" to Effect(setOf("depth", "millis")) { e, v ->
            e.withDuck(v.get("depth", default = 0.6f), v.get("millis", default = 250f))
        },
    )

    /** Every effect a script may use, in order. */
    fun known(): List<String> = effects.keys.sorted()

    /** Fails, listing the names there are, unless [name] is an effect with params [params]. */
    fun check(name: String, params: Collection<String>) {
        val effect = effects[name] ?: throw IllegalArgumentException("Unknown effect \"$name\", expected one of ${known()}")
        val unknown = params.filter { it !in effect.params }
        require(unknown.isEmpty()) { "Unknown param ${unknown.joinToString()} of effect \"$name\", expected one of ${effect.params.sorted()}" }
    }

    /** [effects] with the effect [name] set as [values] say, at [bpm] for anything timed in beats. */
    fun apply(effects: EffectParams, name: String, values: Map<String, Float>, bpm: Double): EffectParams {
        check(name, values.keys)
        return this.effects.getValue(name).apply(effects, Values(values, bpm))
    }
}
