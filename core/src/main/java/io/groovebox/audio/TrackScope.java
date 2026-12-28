package io.groovebox.audio;

import java.lang.invoke.VarHandle;

/**
 * Hands the last moments of each track, and of the mix they make, from the render thread to one
 * display thread, long enough to tell the low notes apart. A track is here as it is heard, after its
 * gain and its effects and with their tails, and in mono, which is how low sounds meet. Tracks that
 * play through one synth are mixed before its effects, so each of them is here as all of that synth's
 * sound for as long as it plays.
 *
 * <p>Each has a ring the renderer goes on writing round, so it never waits and never copies more than
 * the block it made; a display that was held up for so long that the ring came round reads again.
 */
public final class TrackScope {
    /** How many frames a window is: 186 ms at 44.1 kHz, which tells 5 Hz apart. */
    public static final int FRAMES = 8_192;
    private static final int RING = FRAMES * 4;

    private final int[] boundaries;
    // a ring for each track, and the last of them for the mix
    private final float[][] rings;
    // how many frames are written, and safe to read
    private volatile long written;
    private long read;

    /** Each adjacent pair bounds one track shown in the renderer's, which has one per drum row. */
    public TrackScope(int... boundaries) {
        this.boundaries = boundaries.clone();
        if (boundaries.length == 0 || boundaries[0] < 0) throw new IllegalArgumentException("No track range");
        for (int i = 1; i < boundaries.length; i++) {
            if (boundaries[i] < boundaries[i - 1]) throw new IllegalArgumentException("Track range out of order");
        }
        rings = new float[boundaries.length][RING];
    }

    /** How many windows {@link #copyLatest} fills: one for each track, and one for the mix. */
    public int windows() { return rings.length; }

    /** The track after the ones shown together with {@code track}, or just the next if it is not shown. */
    int after(int track) {
        for (int i = 1; i < boundaries.length; i++) {
            if (track >= boundaries[i - 1] && track < boundaries[i]) return boundaries[i];
        }
        return track + 1;
    }

    /** Takes a block of what the tracks sound like, in {@code heard}, and of the {@code mix}. */
    void accept(LevelMeters heard, float[] mix) {
        int at = (int) (written % RING);
        int frames = mix.length / 2;
        for (int i = 0; i < rings.length - 1; i++) heard.mono(boundaries[i], boundaries[i + 1], rings[i], at);
        float[] ring = rings[rings.length - 1];
        for (int frame = 0; frame < frames; frame++) {
            ring[(at + frame) % RING] = (mix[frame * 2] + mix[frame * 2 + 1]) * .5f;
        }
        written += frames;
    }

    /** Copies the newest {@link #FRAMES} of each track, and of the mix after them; false if there is nothing new. */
    public boolean copyLatest(float[][] windows) {
        long end = written;
        if (end == read) return false;
        for (int i = 0; i < rings.length; i++) {
            for (int frame = 0; frame < FRAMES; frame++) {
                long from = end - FRAMES + frame;
                windows[i][frame] = from < 0 ? 0 : rings[i][(int) (from % RING)];
            }
        }
        VarHandle.acquireFence();
        // half the ring is left for the block being written now, longer than any block is
        if (written - end > RING / 2 - FRAMES) return false;
        read = end;
        return true;
    }
}
