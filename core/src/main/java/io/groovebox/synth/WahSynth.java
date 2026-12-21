package io.groovebox.synth;

import io.groovebox.audio.Sample;
import io.groovebox.audio.VoiceSource;

/** Two saws a fourth apart through a swept band-pass and a clipped output stage. */
public final class WahSynth implements LivePitchSynth {
    @Override
    public VoiceSource voice(int midiNote, int heldFrames, int sampleRate) {
        double hz = 440 * Math.pow(2, (midiNote - 69) / 12.0);
        float upper = (float) Math.min(.49, hz / sampleRate);
        float lower = (float) (upper * Math.pow(2, -5.0 / 12));
        int fadeFrames = Math.max(1, Math.min(heldFrames / 4, Math.round(.025f * sampleRate)));
        double hold = (double) heldFrames / sampleRate;
        double sweepAtRelease = Math.min(1, hold);
        return new VoiceSource() {
            private int frame;
            private float a, b;
            private double state1, state2;

            @Override
            public boolean finished() { return frame >= heldFrames; }

            @Override
            public float next() {
                double time = (double) frame++ / sampleRate;
                double input = NovasawDsp.polyBlepSaw(a, upper) + NovasawDsp.polyBlepSaw(b, lower);
                a += upper;
                b += lower;
                if (a >= 1) a -= 1;
                if (b >= 1) b -= 1;

                // The filter lets go halfway through the note, before the volume envelope does.
                double sweep = time < hold / 2 ? Math.min(1, 2 * time)
                        : sweepAtRelease * Math.max(0, 1 - 2 * (time - hold / 2));
                double center = Math.min(.45 * sampleRate, .25 * hz + 2200 * sweep);
                double g = Math.tan(Math.PI * center / sampleRate);
                // Trapezoidal state-variable filter, with reciprocal Q of 0.6.
                double band = (state1 + g * (input - state2)) / (1 + g * (g + .6));
                double low = state2 + g * band;
                state1 = 2 * band - state1;
                state2 = 2 * low - state2;

                double driven = 12 * Math.clamp(.6 * band * amplitude(time) / Math.sqrt(2), -.015, .015);
                // Fade after clipping so even a saturated note goes quiet before the next attack.
                double fade = Math.min(1, (double) (heldFrames - frame) / fadeFrames);
                return (float) (fade * driven / (1 + Math.abs(driven)));
            }
        };
    }

    private static double amplitude(double time) {
        return time < .3 ? time / .3 : Math.max(.5, 1 - .5 * (time - .3) / .7);
    }

    @Override
    public Sample render(int midiNote, int frameCount, int sampleRate) {
        var source = voice(midiNote, frameCount, sampleRate);
        float[] samples = new float[frameCount];
        for (int i = 0; i < samples.length; i++) samples[i] = source.next();
        return Sample.mono(samples);
    }
}
