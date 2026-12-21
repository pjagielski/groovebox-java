package io.groovebox.synth;

import io.groovebox.audio.AudioEffect;
import io.groovebox.audio.Sample;
import io.groovebox.audio.VoiceSource;
import io.groovebox.model.Glide;

/**
 * A novasaw patch whose parameters can be changed while it plays. The voices it hands out read
 * {@link #params()} on every frame, so a knob turned now is heard in every note that is sounding,
 * not only in the notes that start after it.
 *
 * <p>The field is volatile and the parameters are a record, so the panel's thread can publish a
 * whole new set of values without the audio thread ever seeing half of them.
 */
public final class LiveNovasawSynth implements LivePitchSynth {

    private volatile SynthParams params;
    private volatile LivePitchSynth reference;
    private volatile boolean auditionReference;

    /** Keep the reference at the same note position so A/B works even during a held note. */
    public void compareWith(LivePitchSynth other) {
        auditionReference = false;
        reference = other;
    }

    public boolean auditionReference() {
        return auditionReference;
    }

    public void auditionReference(boolean enabled) {
        auditionReference = enabled && reference != null;
    }
    private volatile EffectParams effects = EffectParams.DEFAULT;

    public LiveNovasawSynth(SynthParams params) {
        this.params = params;
    }

    /** Starts from a ported patch: {@code new LiveNovasawSynth(new AnthemLeadSynth())}. */
    public LiveNovasawSynth(NovasawSynth patch) {
        this(patch.params());
    }

    public SynthParams params() {
        return params;
    }

    public void setParams(SynthParams params) {
        this.params = params;
    }

    public EffectParams effectParams() {
        return effects;
    }

    public void setEffectParams(EffectParams effects) {
        this.effects = effects;
    }

    @Override
    public AudioEffect effects(int sampleRate) {
        return new SynthEffects(sampleRate, this::effectParams);
    }

    @Override
    public VoiceSource voice(int midiNote, int heldFrames, int sampleRate) {
        return voice(midiNote, heldFrames, sampleRate, Glide.NONE);
    }

    @Override
    public VoiceSource voice(int midiNote, int heldFrames, int sampleRate, Glide glide) {
        return voice(midiNote, heldFrames, sampleRate, glide, NovasawVoice.NEUTRAL_VELOCITY);
    }

    @Override
    public VoiceSource voice(int midiNote, int heldFrames, int sampleRate, Glide glide, float velocity) {
        var a = new NovasawVoice(midiNote, heldFrames, sampleRate, this::params, glide, velocity);
        var other = reference;
        if (other == null) return a;
        var b = other.voice(midiNote, heldFrames, sampleRate, glide, velocity);
        float step = 1f / Math.max(1, Math.round(sampleRate * .005f));
        return new VoiceSource() {
            private float mix = auditionReference ? 1 : 0;

            @Override
            public float next() {
                float left = a.finished() ? 0 : a.next();
                float right = b.finished() ? 0 : b.next();
                mix = auditionReference ? Math.min(1, mix + step) : Math.max(0, mix - step);
                return mix == 1 ? right : left + mix * (right - left);
            }

            @Override
            public boolean finished() {
                return a.finished() && b.finished();
            }
        };
    }

    @Override
    public Sample render(int midiNote, int frameCount, int sampleRate) {
        return render(midiNote, frameCount, sampleRate, Glide.NONE);
    }

    @Override
    public Sample render(int midiNote, int frameCount, int sampleRate, Glide glide) {
        var other = reference;
        if (auditionReference && other != null) return other.render(midiNote, frameCount, sampleRate, glide);
        return NovasawSynth.render(midiNote, frameCount, sampleRate, params, glide);
    }
}
