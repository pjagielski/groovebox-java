package io.groovebox.synth;

import io.groovebox.audio.Sample;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PianoSynthTest {
    private static final int RATE = 44_100;
    private final PianoSynth piano = new PianoSynth();

    @Test
    void everyKeyIsInTuneAndAboutAsLoud() {
        for (int key : new int[] {33, 57, 69, 84, 93}) {
            double pitch = 440 * Math.pow(2, (key - 69) / 12.0);
            float[] note = piano.render(key, RATE, RATE).copyMono();
            double there = strength(note, pitch, 4_000, 30_000);
            for (double cents : new double[] {-60, 60}) {
                assertTrue(there > 2 * strength(note, pitch * Math.pow(2, cents / 1200), 4_000, 30_000), key + " at " + cents);
            }
            assertEquals(0.12, level(note, 0, RATE / 4), 0.04, "key " + key);
            assertTrue(peak(note) < 0.8, key + " peaks at " + peak(note));
        }
    }

    @Test
    void aNoteDiesAwayAndDarkensAsItRings() {
        float[] note = piano.render(57, 3 * RATE, RATE).copyMono();
        double early = level(note, 2_000, 12_000);
        double late = level(note, 2 * RATE, 2 * RATE + 10_000);
        assertTrue(late < early / 2 && late > early / 50, early + " then " + late);
        double pitch = 220;
        double brightEarly = strength(note, pitch * 6, 2_000, 12_000) / strength(note, pitch, 2_000, 12_000);
        double brightLate = strength(note, pitch * 6, 2 * RATE, 2 * RATE + 10_000) / strength(note, pitch, 2 * RATE, 2 * RATE + 10_000);
        assertTrue(brightLate < brightEarly / 2, brightEarly + " then " + brightLate);
    }

    @Test
    void theDamperEndsANoteWhenItsKeyIsLetGo() {
        float[] note = piano.render(57, RATE / 2, RATE).copyMono();
        assertTrue(note.length > RATE / 2);
        assertTrue(level(note, note.length - 2_000, note.length) < level(note, RATE / 2 - 2_000, RATE / 2) / 100);
        assertEquals(0, note[0], 1e-3f, "and it begins without a click");
        assertEquals(0, note[note.length - 1], 1e-3f);
    }

    @Test
    void theSameKeyIsTheSameSoundEachTimeAndWide() {
        Sample once = piano.render(60, 5_000, RATE);
        assertTrue(once.stereo());
        org.junit.jupiter.api.Assertions.assertArrayEquals(once.copyMono(), piano.render(60, 5_000, RATE).copyMono());
    }

    private static double level(float[] note, int from, int until) {
        double sum = 0;
        for (int i = from; i < until; i++) {
            sum += note[i] * note[i];
        }
        return Math.sqrt(sum / (until - from));
    }

    private static double peak(float[] note) {
        double peak = 0;
        for (float value : note) {
            peak = Math.max(peak, Math.abs(value));
        }
        return peak;
    }

    // how much of one frequency there is, under a window so its neighbours do not leak in
    private static double strength(float[] note, double hertz, int from, int until) {
        double cos = 0;
        double sin = 0;
        for (int i = from; i < until; i++) {
            double window = 0.5 - 0.5 * Math.cos(2 * Math.PI * (i - from) / (until - from));
            cos += note[i] * window * Math.cos(2 * Math.PI * hertz * i / RATE);
            sin += note[i] * window * Math.sin(2 * Math.PI * hertz * i / RATE);
        }
        return Math.hypot(cos, sin) / (until - from);
    }
}
