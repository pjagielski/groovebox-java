package io.groovebox.audio;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MixStutterTest {
    @Test
    void aMillisecondSliceFadesOutAsSoonAsItIsReleased() {
        var tempo = TempoMap.starting(120, 1_000);
        var stutter = new MixStutter(1_000);
        var mix = new float[2 * 128];
        Arrays.fill(mix, 0.25f);
        stutter.process(mix, 0, tempo);
        stutter.trigger(40);
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 128, tempo);
        assertEquals(0.25f, mix[8]);

        stutter.release();
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 256, tempo);
        assertEquals(0.5f, mix[0]);
        assertEquals(0.75f, mix[2]);
    }

    @Test
    void aHeldSyncSliceChangesRateWithTheTempoAndKeepsItsPlace() {
        var tempo = TempoMap.starting(120, 1_000);
        var stutter = new MixStutter(1_000);
        var history = new float[2 * 500];
        for (int frame = 0; frame < 500; frame++) {
            history[2 * frame] = frame / 1_000f;
        }
        stutter.process(history, 0, tempo);
        stutter.triggerBeats(1);
        stutter.process(new float[2 * 100], 500, tempo);

        var mix = new float[2 * 256];
        stutter.process(mix, 600, tempo.at(600, 240));
        assertEquals(0.100f, mix[0], "continue from the position the old tempo reached");
        assertEquals(0.102f, mix[2], "read twice as fast");
        assertEquals(0.498f, mix[2 * 199], "reach the end of the frozen slice");
        assertEquals(0.008f, mix[2 * 204], "wrap at the new tempo");
    }

    @Test
    void beatLengthsCaptureAndRepeatDifferentNumbersOfFramesAtDifferentTempos() {
        double[] divisions = {1.0 / 6, 1.0 / 3, 0.5, 1};
        int[] at120 = {83, 167, 250, 500};
        int[] at60 = {167, 333, 500, 1_000};
        for (int bpm : new int[] {60, 120}) {
            var tempo = TempoMap.starting(bpm, 1_000);
            int[] expected = bpm == 120 ? at120 : at60;
            for (int zone = 0; zone < divisions.length; zone++) {
                var stutter = new MixStutter(1_000);
                int start = 2_250;
                var mix = new float[2 * start];
                for (int frame = 0; frame < start; frame++) {
                    mix[2 * frame] = (float) frame / start;
                }
                stutter.process(mix, 0, tempo);
                stutter.triggerBeats(divisions[zone]);
                Arrays.fill(mix, 0);
                stutter.process(mix, start, tempo);
                int length = expected[zone];
                float fourthFrame = (float) (start - length + 3) / start;
                assertEquals(fourthFrame, mix[2 * 3]);
                assertEquals(fourthFrame, mix[2 * (length + 3)]);
            }
        }
    }

    @Test
    void holdingSyncedStutterKeepsItRunningPastSeveralBeats() {
        TempoMap tempo = TempoMap.starting(120, 1_000);
        var stutter = new MixStutter(1_000);
        var mix = new float[2 * 128];
        Arrays.fill(mix, 0.25f);
        stutter.process(mix, 0, tempo);
        stutter.triggerBeats(0.04);
        for (int frame = 128; frame < 1_280; frame += 128) {
            Arrays.fill(mix, 0.75f);
            stutter.process(mix, frame, tempo);
            assertEquals(0.25f, mix[8], "held at frame " + frame);
        }
        stutter.release();
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 1_280, tempo);
        assertEquals(0.25f, mix[8]);
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 1_408, tempo);
        assertEquals(0.25f, mix[2 * (1_497 - 1_408)]);
        assertEquals(0.75f, mix[2 * (1_500 - 1_408)]);
    }

    @Test
    void aLateTapGetsOnePassAndItsExitFollowsTheTempo() {
        TempoMap tempo = TempoMap.starting(120, 1_000);
        var stutter = new MixStutter(1_000);
        var mix = new float[2 * 128];
        Arrays.fill(mix, 0.25f);
        stutter.process(mix, 256, tempo);

        // Only 116 frames until beat 1, too short for this 120-frame slice.
        stutter.triggerBeats(0.24);
        stutter.release();
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 384, tempo);
        assertEquals(0.25f, mix[2 * (500 - 384)]);

        // Beat 2 moves from frame 1000 to 756 as the tempo doubles.
        tempo = tempo.at(512, 240);
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 512, tempo);
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 640, tempo);
        assertEquals(0.25f, mix[2 * (753 - 640)]);
        assertEquals(0.75f, mix[2 * (756 - 640)]);
    }

    @Test
    void releasingEffectsCancelsTheFillBeforeTheBeat() {
        TempoMap tempo = TempoMap.starting(120, 1_000);
        var stutter = new MixStutter(1_000);
        var mix = new float[2 * 128];
        Arrays.fill(mix, 0.25f);
        stutter.process(mix, 0, tempo);
        stutter.triggerBeats(0.04);
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 128, tempo);
        assertEquals(0.25f, mix[8]);

        stutter.cancel();
        Arrays.fill(mix, 0.75f);
        stutter.process(mix, 256, tempo);
        assertEquals(0.5f, mix[0]);
        assertEquals(0.75f, mix[2]);
    }
}
