package io.groovebox.model;

/** Linear amplitude used by mixer channels and the master, with 1 at unity and room for 6 dB of boost. */
public final class MixGain {
    public static final float MAX = (float) Math.pow(10, 6.0 / 20);

    private MixGain() {
    }

    public static float requireValid(float gain) {
        if (!Float.isFinite(gain) || gain < 0 || gain > MAX) {
            throw new IllegalArgumentException("Gain must be between silence and +6 dB");
        }
        return gain;
    }
}
