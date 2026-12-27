package io.groovebox.audio;

import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ScatterRepeatTest {
    private static final TempoMap TEMPO = TempoMap.starting(120, 1_000);

    @Test
    void scattersACapturedAttackFromTheGridAndLeavesSkippedStepsDry() {
        // This seed hits the first 50% roll, chooses six subdivisions and skips the next roll.
        var scatter = new ScatterRepeat(1_000, new SplittableRandom(7));
        scatter.probability(0.5);
        int start = 219;
        float[] mix = ramp(start, 420);
        scatter.process(mix, start, TEMPO);

        assertEquals(dry(290), at(mix, start, 290, 0), 1e-6, "first subdivision is the input");
        assertEquals(-dry(252), at(mix, start, 294, 1), 1e-6, "first repeat reads from the grid-aligned capture");
        assertEquals(at(mix, start, 294, 0), at(mix, start, 335, 0), 1e-6, "same capture and pan across the step");
        assertEquals(at(mix, start, 294, 1), at(mix, start, 335, 1), 1e-6);
        assertEquals(dry(252) * (1 - 0.28053248f), at(mix, start, 294, 0), 1e-6, "pan only the repeated audio");
        assertEquals(dry(600), at(mix, start, 600, 0), 1e-6, "skipped step leaves the input alone");
    }

    @Test
    void releasesToDryInsideTheNextBlockAndStaysBypassed() {
        var scatter = new ScatterRepeat(1_000, new SplittableRandom(7));
        scatter.probability(1);
        float[] before = ramp(0, 100);
        scatter.process(before, 0, TEMPO);
        assertNotEquals(dry(99), before[198]);

        scatter.probability(0);
        float[] after = ramp(100, 128);
        scatter.process(after, 100, TEMPO);
        assertNotEquals(dry(100), after[0], "the last wet value fades out");
        assertEquals(dry(101), after[2], 1e-6);
        float[] next = ramp(228, 128);
        scatter.process(next, 228, TEMPO);
        assertArrayEquals(ramp(228, 128), next);
    }

    @Test
    void movesTheEndOfAnActiveStepWhenTheTempoChanges() {
        var scatter = new ScatterRepeat(1_000, new SplittableRandom(7));
        scatter.probability(1);
        scatter.process(ramp(0, 100), 0, TEMPO);
        float[] slower = ramp(100, 320);
        scatter.process(slower, 100, TEMPO.at(100, 60));
        assertNotEquals(dry(399), at(slower, 100, 399, 0), "the old step continues up to frame 399");
        assertEquals(dry(401), at(slower, 100, 401, 0), 1e-6, "the next step starts with a fresh capture");
    }

    @Test
    void aHalfNoteStepCanRepeatAWholeQuarterNoteAtLowTempo() {
        var scatter = new ScatterRepeat(1_000, new SplittableRandom(7));
        scatter.timing(new ScatterTiming(ScatterTiming.Step.HALF, ScatterTiming.Range.TWO));
        scatter.probability(1);
        float[] mix = ramp(0, 3_004);
        scatter.process(mix, 0, TempoMap.starting(40, 1_000));

        assertEquals(dry(1_499), at(mix, 0, 1_499, 0), 1e-6, "a full quarter note plays through");
        assertEquals(-dry(2), at(mix, 0, 1_502, 1), 1e-6, "the quarter note repeats from its start");
        assertEquals(-dry(1_498), at(mix, 0, 2_998, 1), 1e-6, "the capture keeps the entire long slice");
        assertEquals(dry(3_001), at(mix, 0, 3_001, 0), 1e-6, "the next half note starts a new step");
    }

    @Test
    void changingTheStepGridDuringARepeatWaitsForAnAlignedBoundary() {
        var scatter = new ScatterRepeat(1_000, new SplittableRandom(7));
        scatter.probability(1);
        scatter.process(ramp(0, 100), 0, TEMPO);
        scatter.timing(new ScatterTiming(ScatterTiming.Step.HALF, ScatterTiming.Range.TWO));
        float[] mix = ramp(100, 1_420);
        scatter.process(mix, 100, TEMPO);

        assertNotEquals(dry(200), at(mix, 100, 200, 0), "the eighth-note step keeps playing");
        assertEquals(dry(500), at(mix, 100, 500, 0), 1e-6, "dry until the next half note");
        assertEquals(dry(1_499), at(mix, 100, 1_499, 0), 1e-6, "the new capture starts on the half-note grid");
        float left = at(mix, 100, 1_502, 0);
        float right = at(mix, 100, 1_502, 1);
        assertEquals(dry(1_002), Math.max(left, -right), 1e-6, "the longer capture repeats");
    }

    private static float[] ramp(int start, int frames) {
        float[] result = new float[2 * frames];
        for (int frame = 0; frame < frames; frame++) {
            result[2 * frame] = dry(start + frame);
            result[2 * frame + 1] = -result[2 * frame];
        }
        return result;
    }

    private static float dry(int frame) {
        return 0.1f + frame / 1_000f;
    }

    private static float at(float[] mix, int start, int frame, int channel) {
        return mix[2 * (frame - start) + channel];
    }
}
