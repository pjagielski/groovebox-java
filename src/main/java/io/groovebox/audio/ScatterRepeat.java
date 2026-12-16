package io.groovebox.audio;

import java.util.SplittableRandom;

/**
 * On each grid step, decides whether to scatter the stereo mix. On a hit, the first
 * subdivision plays through and is captured, then the capture fills the rest of that step.
 * The transport drives every boundary, so the surrounding music keeps moving underneath.
 */
final class ScatterRepeat {
    private static final int CHANNELS = 2;

    private final SplittableRandom random;
    private final int fadeFrames;
    // The longest slice is a quarter note, with room below the app's minimum tempo.
    private final float[] slice;
    private volatile double probability;
    private volatile ScatterTiming timing = ScatterTiming.DEFAULT;
    private double nextStepBeat = -1;
    private double stepBeat;
    private double stepBeats;
    private int divisions;
    private int pass;
    private int captured;
    private double phase;
    private float gainLeft, gainRight;
    private float lastLeft, lastRight;
    private float fromLeft, fromRight;
    private int fade;

    ScatterRepeat(int sampleRate) {
        this(sampleRate, new SplittableRandom());
    }

    ScatterRepeat(int sampleRate, SplittableRandom random) {
        this.random = random;
        fadeFrames = Math.max(1, (int) Math.round(sampleRate * 0.002));
        slice = new float[2 * sampleRate * CHANNELS];
    }

    void probability(double next) {
        probability = Math.clamp(next, 0, 1);
    }

    void timing(ScatterTiming next) {
        timing = next;
    }

    void process(float[] mix, long position, TempoMap tempo) {
        double chance = probability;
        ScatterTiming settings = timing;
        if (!(chance > 0)) {
            if (pass > 0) smooth();
            nextStepBeat = -1;
            divisions = 0;
            pass = 0;
            if (fade == 0) return;
        } else if (nextStepBeat < 0) {
            double beats = settings.step().beats();
            nextStepBeat = Math.floor(tempo.beatAt(position) / beats) * beats;
            if (tempo.frameAt(nextStepBeat) < position) nextStepBeat += beats;
        }

        long stepFrame = nextStepBeat < 0 ? Long.MAX_VALUE : tempo.frameAt(nextStepBeat);
        long repeatFrame = repeatFrame(tempo);
        double rate = playbackRate(tempo);
        for (int sample = 0; sample < mix.length; sample += CHANNELS) {
            long frame = position + sample / CHANNELS;
            if (frame >= stepFrame) {
                beginStep(chance, settings);
                stepFrame = tempo.frameAt(nextStepBeat);
                repeatFrame = repeatFrame(tempo);
            } else if (frame >= repeatFrame) {
                pass++;
                phase = 0;
                if (captured > 0) smooth();
                rate = playbackRate(tempo);
                repeatFrame = repeatFrame(tempo);
            }

            float left = mix[sample];
            float right = mix[sample + 1];
            if (pass > 0 && captured > 0) {
                // A tempo change can shorten or stretch a pass. Keep the phase already reached.
                double read = Math.min(phase, captured - 1);
                int first = (int) read;
                int second = Math.min(first + 1, captured - 1);
                float fraction = (float) (read - first);
                left = blend(slice[2 * first], slice[2 * second], fraction) * gainLeft;
                right = blend(slice[2 * first + 1], slice[2 * second + 1], fraction) * gainRight;
                phase += rate;
            } else if (divisions != 0 && pass == 0 && captured < slice.length / CHANNELS) {
                slice[2 * captured] = left;
                slice[2 * captured + 1] = right;
                captured++;
            }

            if (fade > 0) {
                float weight = (fadeFrames - --fade) / (float) fadeFrames;
                left = blend(fromLeft, left, weight);
                right = blend(fromRight, right, weight);
            }
            mix[sample] = lastLeft = left;
            mix[sample + 1] = lastRight = right;
        }
    }

    private void beginStep(double chance, ScatterTiming settings) {
        if (pass > 0) smooth();
        stepBeat = nextStepBeat;
        stepBeats = settings.step().beats();
        pass = 0;
        captured = 0;
        // Let the old step finish, then wait for the first boundary on the new grid.
        double aligned = Math.ceil(stepBeat / stepBeats) * stepBeats;
        if (aligned > stepBeat) {
            nextStepBeat = aligned;
            divisions = 0;
            return;
        }
        nextStepBeat = stepBeat + stepBeats;
        divisions = random.nextDouble() < chance ? settings.range().pick(random) : 0;
        if (divisions != 0) {
            float pan = (float) random.nextDouble(-0.35, 0.35);
            gainLeft = 1 - Math.max(0, pan);
            gainRight = 1 + Math.min(0, pan);
        }
    }

    private long repeatFrame(TempoMap tempo) {
        return pass + 1 < divisions ? tempo.frameAt(stepBeat + stepBeats * (pass + 1) / divisions) : Long.MAX_VALUE;
    }

    private double playbackRate(TempoMap tempo) {
        return divisions != 0 ? captured / (double) Math.max(1, tempo.frames(stepBeats / divisions)) : 1;
    }

    private void smooth() {
        fromLeft = lastLeft;
        fromRight = lastRight;
        fade = fadeFrames;
    }

    private static float blend(float first, float second, float weight) {
        return first + (second - first) * weight;
    }
}
