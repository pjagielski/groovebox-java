package io.groovebox.audio;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hands overlapping windows of stereo master audio from one render thread to one display thread.
 * Each keeps its own buffer while a third holds the latest complete window, so a slow display can
 * miss windows without making the renderer wait or see a buffer being drawn.
 */
public final class AudioScope {
    public static final int FRAMES = 2_048;
    private static final int SAMPLES = FRAMES * 2;
    private static final int READY = 4;
    private static final int INDEX = 3;

    private final float[][] buffers = new float[3][SAMPLES];
    private final AtomicInteger exchange = new AtomicInteger(2);
    private int writing;
    private int filled;
    private int reading = 1;

    void accept(float[] mix) {
        int from = 0;
        while (from < mix.length) {
            int count = Math.min(SAMPLES - filled, mix.length - from);
            System.arraycopy(mix, from, buffers[writing], filled, count);
            from += count;
            filled += count;
            if (filled == SAMPLES) {
                int complete = writing;
                writing = exchange.getAndSet(complete | READY) & INDEX;
                // Keep the latter half so the display gets a new window twice as often.
                filled = SAMPLES / 2;
                System.arraycopy(buffers[complete], filled, buffers[writing], 0, filled);
            }
        }
    }

    /** Copies the newest complete window into an interleaved stereo array on the display thread. */
    public boolean copyLatest(float[] stereo) {
        if ((exchange.get() & READY) == 0) return false;
        reading = exchange.getAndSet(reading) & INDEX;
        System.arraycopy(buffers[reading], 0, stereo, 0, SAMPLES);
        return true;
    }
}
