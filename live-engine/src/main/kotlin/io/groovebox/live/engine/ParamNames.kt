package io.groovebox.live.engine

import io.groovebox.synth.ChannelFilter
import io.groovebox.synth.EffectParams
import io.groovebox.synth.Saturation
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

        /** What [name] was set to, or null. */
        fun given(name: String): Float? = values[name]

        /** How many beats apart a delay's repeats are. */
        fun apart(): Float = get("echo", "beats", default = 0.75f)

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
        "hpf" to Effect(setOf("cutoff", "res", "resonance")) { e, v ->
            e.filtered(ChannelFilter.HIGH_PASS, v.get("cutoff", default = 2000f), v.get("res", "resonance", default = 0.2f))
        },
        "pan" to Effect(setOf("pos")) { e, v -> e.withPan(v.get("pos", default = 0f)) },
        "dist" to Effect(setOf("drive", "trim")) { e, v ->
            e.driven(e.shape(), v.get("drive", default = 0.5f), v.get("trim", default = e.outputTrim()))
        },
        // punkt's echo is how many beats apart the repeats are, and its echotime how many it takes them
        // to die away, 60 dB down, as SuperCollider's CombL counts it: a feedback, by another name
        "delay" to Effect(setOf("mix", "level", "echo", "feedback", "echotime", "beats", "tone")) { e, v ->
            e.withDelayMix(v.get("mix", "level", default = 0.3f))
                .withDelayFeedback(v.given("feedback") ?: v.given("echotime")?.let { dying(v.apart(), it) } ?: 0.4f)
                .withDelayMillis(v.millis(v.apart()))
                .withDelayTone(v.get("tone", default = e.delayTone()))
        },
        // punkt's track reverb is a level of a wet signal mixed drywet: here one mix, both at once
        "reverb" to Effect(setOf("mix", "level", "drywet", "room", "size", "damp", "damping")) { e, v ->
            e.withReverbMix((v.get("mix", "drywet", default = 0.3f) * v.get("level", default = 1f)).coerceIn(0f, 1f))
                .withReverbSize(v.get("room", "size", default = e.reverbSize()))
                .withReverbDamping(v.get("damp", "damping", default = e.reverbDamping()))
        },
        // punkt's krush divides the sample rate by crush and cuts the bits; the box's crush is one
        // amount from clean to wrecked, so it takes whichever of the two wrecks more. punkt's amp
        // and sus faded each note out, which the box's envelopes already do.
        "krush" to Effect(setOf("bits", "crush", "amp", "sus")) { e, v ->
            val byRate = 1f - 1f / v.get("crush", default = 1f).coerceAtLeast(1f)
            val byBits = (16f - v.get("bits", default = 16f)) / 16f
            e.withCrush(maxOf(byRate, byBits).coerceIn(0f, 1f))
        },
        // punkt's DJ filter: 0 to 0.5 sweeps a low-pass from 20 Hz up to 10 kHz, 0.5 to 1 a high-pass.
        // Right in the middle the channel is open. res is SuperCollider's reciprocal Q, 1 being no
        // peak at all.
        "djf" to Effect(setOf("cutoff", "res")) { e, v ->
            val cutoff = v.get("cutoff", default = 0.5f)
            val res = (1f - v.get("res", default = 0.9f)).coerceIn(0f, 1f)
            fun hertz(along: Float) = (20.0 * Math.pow(500.0, along / 0.5)).toFloat()
            when {
                cutoff < 0.5f -> e.filtered(ChannelFilter.TWO_POLE, hertz(cutoff), res)
                cutoff > 0.5f -> e.filtered(ChannelFilter.HIGH_PASS, hertz(cutoff - 0.5f), res)
                else -> e.filtered(ChannelFilter.OFF, e.filterCutoffHz(), e.filterResonance())
            }
        },
        // folded rather than clipped, as punkt's fold2 did
        "waveDist" to Effect(setOf("shape")) { e, v ->
            e.driven(Saturation.FOLD, v.get("shape", default = 0.2f), e.outputTrim())
        },
        "crush" to Effect(setOf("crush")) { e, v -> e.withCrush(v.get("crush", default = 0.5f)) },
        "duck" to Effect(setOf("depth", "millis")) { e, v ->
            e.withDuck(v.get("depth", default = 0.6f), v.get("millis", default = 250f))
        },
    )

    // how loud each repeat [apart] beats after the last is, for them to be 60 dB down in [beats]
    private fun dying(apart: Float, beats: Float): Float =
        if (beats <= 0f) 0f else Math.pow(0.001, apart.toDouble() / beats).toFloat()

    // punkt's effects that the box has nothing to play with: a script that names one is told so,
    // rather than that it misspelt a name it got right
    private val unplayed = setOf("squiz", "comp", "chorus")

    /**
     * The effect that gates each note [chop] times a beat, open for the first half of each. It is not
     * a channel's but the note's, as it starts with it, so it is played by the bridge: see [chop].
     */
    const val CHOP = "chop"

    /** Every effect a script may use, in order. */
    fun known(): List<String> = (effects.keys + CHOP).sorted()

    /** Every param of the effect [name], in order, or none for one there is not. */
    fun params(name: String): List<String> = if (name == CHOP) listOf(CHOP) else effects[name]?.params.orEmpty().sorted()

    /** How many times a beat the [values] of a `chop` gate a note, checked. */
    fun chop(values: Map<String, Float>): Float {
        val unknown = values.keys - CHOP
        require(unknown.isEmpty()) { "Unknown param ${unknown.joinToString()} of effect \"$CHOP\", expected \"$CHOP\"" }
        val times = values[CHOP] ?: 2f
        require(times > 0f && times <= MOST_CHOPS) { "A note is chopped more than 0 and at most $MOST_CHOPS times a beat, not $times" }
        return times
    }

    private const val MOST_CHOPS = 32f

    /** Fails, listing the names there are, unless [name] is an effect with params [params]. */
    fun check(name: String, params: Collection<String>) {
        require(name !in unplayed) { "The effect \"$name\" is punkt's and has no counterpart in the engine yet; it plays ${known()}" }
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
