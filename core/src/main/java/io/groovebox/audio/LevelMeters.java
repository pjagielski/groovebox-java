package io.groovebox.audio;

import java.util.Arrays;

/** Reused per-track buffers that measure the sum of simultaneous voices without touching the audio mix. */
final class LevelMeters {
    private float[][] tracks = new float[0][];
    private final int frames;
    LevelMeters(int frames) { this.frames = frames; }
    void begin(int count) {
        if (tracks.length != count) tracks = new float[count][frames * 2];
        for (float[] track : tracks) Arrays.fill(track, 0);
    }
    void add(int track, int frame, float left, float right) {
        if (track < 0 || track >= tracks.length) return;
        tracks[track][frame * 2] += left; tracks[track][frame * 2 + 1] += right;
    }

    /** Fold the visible channel's rows down to one pre-effects trace for the engine view. */
    void trace(int first, int end, float[] samples) {
        Arrays.fill(samples, 0);
        for (int track = first; track < Math.min(end, tracks.length); track++) {
            float[] stereo = tracks[track];
            for (int i = 0; i < samples.length; i++) {
                int at = 2 * (i * (frames - 1) / (samples.length - 1));
                samples[i] += (stereo[at] + stereo[at + 1]) * .5f;
            }
        }
    }
    /** The tracks from {@code first} to {@code end} summed to mono into {@code ring}, from {@code at} and round. */
    void mono(int first, int end, float[] ring, int at) {
        for (int frame = 0; frame < frames; frame++) {
            float sum = 0;
            for (int track = first; track < Math.min(end, tracks.length); track++) {
                sum += tracks[track][frame * 2] + tracks[track][frame * 2 + 1];
            }
            ring[(at + frame) % ring.length] = sum * .5f;
        }
    }
    MixLevels finish(float[] output) {
        float[] peaks = new float[tracks.length];
        for (int i = 0; i < peaks.length; i++) peaks[i] = peak(tracks[i]);
        return new MixLevels(peaks, peak(output));
    }
    private static float peak(float[] audio) {
        float peak = 0; for (float value : audio) peak = Math.max(peak, Math.abs(value)); return peak;
    }
}
