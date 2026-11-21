package io.groovebox.audio;

/**
 * Keeps a rolling copy of the live stereo mix. While held, it plays a frozen slice over that
 * mix, which keeps running so that letting go picks up the song where it has got to.
 */
final class MixStutter {
    private static final int CHANNELS = 2;
    private static final int MAX_MILLIS = 120;
    private static final int FADE_MILLIS = 2;

    private final int sampleRate;
    private final int fadeFrames;
    private final float[] history;
    private final float[] slice;
    private volatile int requestedMillis;
    private int activeMillis;
    private int historyWrite;
    private int sliceFrames;
    private int sliceFrame;
    private int wetFrames;
    private float seamLeft, seamRight;
    private float lastLeft, lastRight;

    MixStutter(int sampleRate) {
        this.sampleRate = sampleRate;
        fadeFrames = frames(FADE_MILLIS);
        history = new float[frames(MAX_MILLIS) * CHANNELS];
        slice = new float[history.length];
    }

    void hold(int millis) {
        requestedMillis = Math.clamp(millis, 0, MAX_MILLIS);
    }

    void process(float[] mix) {
        int wanted = requestedMillis;
        if (wanted != activeMillis) {
            activeMillis = wanted;
            if (wanted > 0) capture(frames(wanted));
        }
        // Keep the source mix in the history even when the audience is hearing the frozen slice.
        remember(mix);
        for (int i = 0; i < mix.length && (wanted > 0 || wetFrames > 0); i += CHANNELS) {
            if (wanted > 0) wetFrames = Math.min(fadeFrames, wetFrames + 1);
            else wetFrames--;

            // Ramp from the last output value at the wrap. The repeat keeps its full period.
            float seam = Math.min(1f, (float) sliceFrame / fadeFrames);
            int read = sliceFrame * CHANNELS;
            lastLeft = blend(seamLeft, slice[read], seam);
            lastRight = blend(seamRight, slice[read + 1], seam);
            float wet = (float) wetFrames / fadeFrames;
            mix[i] = blend(mix[i], lastLeft, wet);
            mix[i + 1] = blend(mix[i + 1], lastRight, wet);

            if (++sliceFrame == sliceFrames) {
                sliceFrame = 0;
                seamLeft = lastLeft;
                seamRight = lastRight;
            }
        }
    }

    private void capture(int frames) {
        sliceFrames = frames;
        sliceFrame = 0;
        int count = frames * CHANNELS;
        int start = Math.floorMod(historyWrite - count, history.length);
        int first = Math.min(count, history.length - start);
        System.arraycopy(history, start, slice, 0, first);
        System.arraycopy(history, 0, slice, first, count - first);
        seamLeft = wetFrames == 0 ? slice[0] : lastLeft;
        seamRight = wetFrames == 0 ? slice[1] : lastRight;
    }

    private void remember(float[] mix) {
        if (mix.length >= history.length) {
            System.arraycopy(mix, mix.length - history.length, history, 0, history.length);
            historyWrite = 0;
            return;
        }
        int first = Math.min(mix.length, history.length - historyWrite);
        System.arraycopy(mix, 0, history, historyWrite, first);
        System.arraycopy(mix, first, history, 0, mix.length - first);
        historyWrite = (historyWrite + mix.length) % history.length;
    }

    private int frames(int millis) {
        return Math.max(1, (int) Math.round(millis * (sampleRate / 1_000.0)));
    }

    private static float blend(float dry, float wet, float amount) {
        return dry * (1 - amount) + wet * amount;
    }
}
