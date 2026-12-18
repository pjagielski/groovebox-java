package io.groovebox.synth;

import io.groovebox.audio.AudioEffect;
import io.groovebox.audio.EffectSource;
import io.groovebox.audio.VoiceSource;
import io.groovebox.model.Glide;

/**
 * A synth whose notes the engine can play as they are made, rather than rendering each note to a
 * {@link io.groovebox.audio.Sample} first. That is the difference between a knob heard
 * from the next loop and a knob heard right now, in the note already sounding.
 */
public interface LivePitchSynth extends PitchSynth, EffectSource {

    /** A voice for one note: {@code heldFrames} long, ringing on for its release after that. */
    VoiceSource voice(int midiNote, int heldFrames, int sampleRate);

    /** As above, gliding as {@code glide} says, its steps in frames; by default on the first note only. */
    default VoiceSource voice(int midiNote, int heldFrames, int sampleRate, Glide glide) {
        return voice(midiNote, heldFrames, sampleRate);
    }

    /**
     * As above, struck at {@code velocity}, for a synth whose sound changes with it; by default it
     * does not, and the engine sets the level itself.
     */
    default VoiceSource voice(int midiNote, int heldFrames, int sampleRate, Glide glide, float velocity) {
        return voice(midiNote, heldFrames, sampleRate, glide);
    }

    /**
     * What this synth's voices are heard through — a delay, a reverb — or null for none. The engine
     * asks once per session and keeps it, so the tail survives between notes and between loops.
     */
    @Override
    default AudioEffect effects(int sampleRate) {
        return null;
    }
}
