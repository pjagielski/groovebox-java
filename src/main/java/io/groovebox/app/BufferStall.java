package io.groovebox.app;

import io.groovebox.audio.AudioEngine;

/** A full output queue draining without writes, independent of the playing session. */
record BufferStall(AudioEngine.OutputBuffer size) {
    static final double BLOCK_MS = 1000.0 * AudioEngine.DEFAULT_BLOCK_SIZE / AudioEngine.DEFAULT_SAMPLE_RATE;
    static final double PAUSE_MS = 50;
    static final int SLOWDOWN = 40;

    double capacity() { return size.blocks() * BLOCK_MS; }
    double remaining(double millis) { return Math.max(0, capacity() - millis); }
    double gap() { return Math.max(0, PAUSE_MS - capacity()); }
}
