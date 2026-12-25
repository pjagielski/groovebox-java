package io.groovebox.synth;

import io.groovebox.audio.Sample;
import io.groovebox.model.Glide;

/**
 * Synthesizes one pitched tone (not a sequence — see {@code Voice.Pitch}, the note-model
 * counterpart this renders). Implemented by {@link NovasawSynth} and its patches.
 */
@FunctionalInterface
public interface PitchSynth {

    Sample render(int midiNote, int frameCount, int sampleRate);

    /**
     * The note gliding as {@code glide} says, its steps in frames. A synth that cannot glide plays
     * the note it starts on, which is the most it can do with a slide.
     */
    default Sample render(int midiNote, int frameCount, int sampleRate, Glide glide) {
        return render(midiNote, frameCount, sampleRate);
    }

    /**
     * Whether the note is a kick, which the sidechain ducks to as it does to the kit's: so it can be
     * when what is played by the note is a recording of one. No note of a real synth is.
     */
    default boolean kicks(int midiNote) {
        return false;
    }
}
