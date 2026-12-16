package io.groovebox.audio;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Keeps a rolling copy of the live stereo mix. The frozen slice follows the tempo while held.
 * Sync releases it on a beat. The song keeps running underneath.
 */
final class MixStutter {
    private static final int CHANNELS = 2;
    private static final int MAX_MILLIS = 120;
    // One quarter note at 30 BPM, with room below the tempo control's 40 BPM minimum.
    private static final int HISTORY_MILLIS = 2_000;
    private static final int FADE_MILLIS = 2;
    private static final Command RELEASE = new Command(0, false, true);
    private static final Command CANCEL = new Command(0, false, false);

    private record Command(double length, boolean synced, boolean released) {
    }

    private final int sampleRate;
    private final int fadeFrames;
    private final float[] history;
    private final float[] slice;
    private final AtomicReference<Command> request = new AtomicReference<>();
    private double releaseBeat = Double.NaN;
    private double sliceBeats;
    private boolean releaseOnBeat;
    private boolean firstPass;
    private int historyWrite;
    private int sliceFrames;
    private double slicePhase;
    private int seamFrame;
    private int wetFrames;
    private float seamLeft, seamRight;
    private float lastLeft, lastRight;

    MixStutter(int sampleRate) {
        this.sampleRate = sampleRate;
        fadeFrames = frames(FADE_MILLIS);
        history = new float[frames(HISTORY_MILLIS) * CHANNELS];
        slice = new float[history.length];
    }

    void trigger(int millis) {
        request.set(new Command(Math.clamp(millis, 1, MAX_MILLIS), false, false));
    }

    void triggerBeats(double beats) {
        if (!Double.isFinite(beats) || beats <= 0 || beats > 1) {
            throw new IllegalArgumentException("Stutter slice must be longer than zero and at most one beat");
        }
        request.set(new Command(beats, true, false));
    }

    void release() {
        // The press and release can both arrive before the renderer takes its next block.
        request.updateAndGet(pending -> {
            if (pending == null) return RELEASE;
            if (pending == CANCEL || pending.released()) return pending;
            return new Command(pending.length(), pending.synced(), true);
        });
    }

    void cancel() {
        request.set(CANCEL);
    }

    void process(float[] mix, long position, TempoMap tempo) {
        Command command = request.getAndSet(null);
        if (command == CANCEL) {
            releaseBeat = Double.NaN;
        } else if (command != null && command.length() > 0) {
            long length = command.synced() ? tempo.frames(command.length()) : frames((int) command.length());
            capture((int) Math.clamp(length, 1, history.length / CHANNELS));
            // Milliseconds set the capture length. Its duration in beats stays fixed as the tempo moves.
            sliceBeats = command.synced() ? command.length() : sliceFrames * tempo.bpm() / 60 / sampleRate;
            releaseOnBeat = command.synced();
            releaseBeat = Double.POSITIVE_INFINITY;
        }
        // Change the speed of the frozen slice without jumping to a different point in it.
        double step = sliceBeats > 0 ? sliceFrames / (double) Math.max(1, tempo.frames(sliceBeats)) : 1;
        if (command != null && command.released() && releaseBeat == Double.POSITIVE_INFINITY) {
            if (!releaseOnBeat) {
                releaseBeat = Double.NaN;
            } else {
                // Leave room for a full first pass and a fade, then follow the tempo to the beat.
                long remaining = firstPass ? (long) Math.ceil((sliceFrames - slicePhase) / step) : 0;
                long earliest = position + Math.max(remaining, fadeFrames);
                double beat = Math.floor(tempo.beatAt(earliest));
                releaseBeat = tempo.frameAt(beat) < earliest ? beat + 1 : beat;
            }
        }
        long untilRelease = Long.MAX_VALUE;
        if (Double.isNaN(releaseBeat)) untilRelease = 0;
        else if (Double.isFinite(releaseBeat)) untilRelease = tempo.frameAt(releaseBeat) - position;
        // Keep the source mix in the history even when the audience is hearing the frozen slice.
        remember(mix);
        int blockFrames = mix.length / CHANNELS;
        for (int frame = 0; frame < blockFrames && (frame < untilRelease || wetFrames > 0); frame++) {
            if (frame < untilRelease) {
                // Finish the fade before the beat, even when it falls in the middle of the block.
                wetFrames = (int) Math.min(Math.min(fadeFrames, wetFrames + 1), untilRelease - frame - 1);
            } else {
                wetFrames--;
            }

            // Ramp from the last output value at the wrap. The repeat keeps its full period.
            float seam = Math.min(1f, (float) seamFrame / fadeFrames);
            int sliceFrame = (int) slicePhase;
            int read = sliceFrame * CHANNELS;
            int next = Math.min(sliceFrame + 1, sliceFrames - 1) * CHANNELS;
            float fraction = (float) (slicePhase - sliceFrame);
            lastLeft = blend(seamLeft, blend(slice[read], slice[next], fraction), seam);
            lastRight = blend(seamRight, blend(slice[read + 1], slice[next + 1], fraction), seam);
            float wet = (float) wetFrames / fadeFrames;
            int i = frame * CHANNELS;
            mix[i] = blend(mix[i], lastLeft, wet);
            mix[i + 1] = blend(mix[i + 1], lastRight, wet);

            slicePhase += step;
            seamFrame++;
            if (slicePhase >= sliceFrames) {
                slicePhase -= sliceFrames;
                seamFrame = 0;
                firstPass = false;
                seamLeft = lastLeft;
                seamRight = lastRight;
            }
        }
        if (untilRelease <= blockFrames) releaseBeat = Double.NaN;
    }

    private void capture(int frames) {
        sliceFrames = frames;
        slicePhase = 0;
        seamFrame = 0;
        firstPass = true;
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
