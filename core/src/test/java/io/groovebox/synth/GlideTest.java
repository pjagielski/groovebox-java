package io.groovebox.synth;

import io.groovebox.model.Glide;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlideTest {
    private static final int RATE = 44_100;

    /** The acid patch as a sine with the filter open, so what is heard is the pitch and the level. */
    private static final SynthParams PLAIN = new AcidBassSynth().params()
            .withWaveform(Waveform.SINE).withCutoff(18_000).withResonance(0).withDrive(0);

    @Test
    void aSlidNoteGlidesToTheNewPitchWithoutBeingStruckAgain() {
        int step = RATE / 2;
        float[] sound = NovasawSynth.render(45, RATE, RATE, PLAIN,
                new Glide(List.of(new Glide.Step(step, 57)))).copyMono();

        assertEquals(110, hertz(sound, step - RATE / 5, step), 2);
        assertEquals(220, hertz(sound, step + RATE / 10, step + RATE / 10 + RATE / 5), 2);
        // a fresh note would come back up to the top of its envelope; this one stays where the
        // decay has left it
        assertTrue(peak(sound, step, step + RATE / 10) < 1.2 * peak(sound, step - RATE / 10, step));
    }

    @Test
    void aGlideIsHeardOnTheWayRatherThanAsAJump() {
        int step = RATE / 2;
        float[] sound = NovasawSynth.render(45, RATE, RATE, PLAIN,
                new Glide(List.of(new Glide.Step(step, 57)))).copyMono();

        double early = hertz(sound, step, step + RATE / 25);
        assertTrue(early > 130 && early < 200, "under way, not there: " + early);
    }

    @Test
    void aLongerGlideTakesLongerToGetThere() {
        int step = RATE / 2;
        var lazy = PLAIN.withRouting(PLAIN.routing().withGlide(.5f));
        float[] sound = NovasawSynth.render(45, RATE, RATE, lazy,
                new Glide(List.of(new Glide.Step(step, 57)))).copyMono();

        // 110 Hz to 220 over half a second: a tenth of a second in it has hardly begun to rise
        double early = hertz(sound, step, step + RATE / 10);
        assertTrue(early > 110 && early < 140, "still near where it set out: " + early);
        double late = hertz(sound, step + RATE / 2 - RATE / 10, step + RATE / 2);
        // all but there, closing in as a 303 does: within a semitone of 220 over its last tenth
        assertTrue(late > 207.6, "all but there by the end of it: " + late);
    }

    private static double hertz(float[] sound, int from, int to) {
        int first = -1, last = -1, crossings = 0;
        for (int i = from + 1; i < to; i++) {
            if (sound[i - 1] < 0 && sound[i] >= 0) {
                if (first < 0) first = i; else crossings++;
                last = i;
            }
        }
        return crossings * (double) RATE / (last - first);
    }

    private static double peak(float[] sound, int from, int to) {
        double peak = 0;
        for (int i = from; i < to; i++) peak = Math.max(peak, Math.abs(sound[i]));
        return peak;
    }
}
