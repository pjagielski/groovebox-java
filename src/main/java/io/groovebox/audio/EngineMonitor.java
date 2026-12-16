package io.groovebox.audio;

import java.util.concurrent.atomic.AtomicInteger;

/** A non-blocking handoff of the visible tracks and the encoded output to the engine display. */
public final class EngineMonitor {
    private static final int POINTS = 160;
    public static final int BINS = 16;
    private static final int HISTORY = AudioEngine.OutputBuffer.EIGHT_BLOCKS.blocks() * BINS;
    private static final int READY = 4;
    private final int[] boundaries;
    private final Block[] blocks = new Block[3];
    private final float[] history = new float[HISTORY];
    // As in AudioScope, the writer and reader each own a block. Only the third changes hands.
    private final AtomicInteger exchange = new AtomicInteger(2);
    private int writing;
    private int reading = 1;
    private boolean received;

    /** Each adjacent pair bounds one visible track in the renderer, which has a track per drum row. */
    public EngineMonitor(int... boundaries) {
        this.boundaries = boundaries.clone();
        if (boundaries.length < 2 || boundaries[0] < 0) throw new IllegalArgumentException("No track range");
        for (int i = 1; i < boundaries.length; i++) {
            if (boundaries[i] <= boundaries[i - 1]) throw new IllegalArgumentException("Empty track range");
        }
        for (int i = 0; i < blocks.length; i++) blocks[i] = new Block(boundaries.length - 1);
    }

    void accept(LevelMeters meters, byte[] pcm, int voices, float gain) {
        Block block = blocks[writing];
        for (int i = 0; i < block.tracks.length; i++) {
            meters.trace(boundaries[i], boundaries[i + 1], block.tracks[i]);
        }
        for (int i = 0; i < POINTS; i++) {
            int offset = 4 * (i * (pcm.length / 4 - 1) / (POINTS - 1));
            block.left[i] = sample(pcm, offset);
            block.right[i] = sample(pcm, offset + 2);
        }
        // Keep enough peaks to draw the queue even when the display skips several writes.
        System.arraycopy(history, 0, history, BINS, history.length - BINS);
        for (int i = 0; i < BINS; i++) {
            float peak = 0;
            for (int j = i * POINTS / BINS; j < (i + 1) * POINTS / BINS; j++) {
                peak = Math.max(peak, Math.max(Math.abs(block.left[j]), Math.abs(block.right[j])));
            }
            history[i] = peak;
        }
        System.arraycopy(history, 0, block.recent, 0, history.length);
        block.activeVoices = voices;
        block.limiterGain = gain;
        writing = exchange.getAndSet(writing | READY) & ~READY;
    }

    private static float sample(byte[] pcm, int offset) {
        return ((pcm[offset] & 255) | pcm[offset + 1] << 8) / 32768f;
    }

    /** The latest complete block, owned by the display until its next read. */
    public Block latest() {
        if ((exchange.get() & READY) != 0) {
            reading = exchange.getAndSet(reading) & ~READY;
            received = true;
        }
        return received ? blocks[reading] : null;
    }

    /** Traces are borrowed by the display and must be treated as read-only. */
    public static final class Block {
        private final float[][] tracks;
        private final float[] left = new float[POINTS];
        private final float[] right = new float[POINTS];
        private final float[] recent = new float[HISTORY];
        private int activeVoices;
        private float limiterGain;

        private Block(int count) { tracks = new float[count][POINTS]; }

        public float[] track(int lane) { return tracks[lane]; }
        public float[] left() { return left; }
        public float[] right() { return right; }
        /** BINS peaks per write, newest block first, in playback order within each block. */
        public float[] recent() { return recent; }
        public int activeVoices() { return activeVoices; }
        public float limiterGain() { return limiterGain; }
    }
}
