package io.groovebox.audio;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SpectrumTest {
    private static final int SIZE = 8_192;
    private final Spectrum spectrum = new Spectrum(SIZE, 44_100);

    @Test
    void aSineIsAsLoudAsItIsAndWhereItIs() {
        for (double hertz : new double[] {41.2, 55, 220, 1_000, 9_000}) {
            float[] levels = new float[Spectrum.POINTS];
            spectrum.measure(sine(hertz, .5), levels, null, null);
            int loudest = loudest(levels);
            assertEquals(1, Spectrum.hertz(loudest) / hertz, .03, "the pitch of " + hertz);
            assertTrue(levels[loudest - 2] < levels[loudest] && levels[loudest + 2] < levels[loudest], "a peak and not a plateau");
            assertEquals(-6.5, levels[loudest], .5, "the level of " + hertz);
            assertTrue(levels[(int) Spectrum.point(hertz * 4 > 16_000 ? hertz / 4 : hertz * 4)] < -60, "and nothing two octaves off");
        }
    }

    @Test
    void twoSoundsMeasuredAtOnceDoNotLeakIntoEachOther() {
        float[] low = new float[Spectrum.POINTS];
        float[] high = new float[Spectrum.POINTS];
        float[] alone = new float[Spectrum.POINTS];
        spectrum.measure(sine(60, .8), low, sine(2_000, .1), high);
        assertEquals(1, Spectrum.hertz(loudest(low)) / 60, .06);
        assertEquals(1, Spectrum.hertz(loudest(high)) / 2_000, .06);
        assertTrue(low[(int) Spectrum.point(2_000)] < -80);
        spectrum.measure(sine(2_000, .1), alone, null, null);
        assertArrayEquals(alone, high, .1f);
    }

    @Test
    void whiteNoiseRisesByThreeDecibelsAnOctaveAndSilenceIsSilent() {
        var random = new Random(1);
        double[] sum = new double[Spectrum.POINTS];
        float[] levels = new float[Spectrum.POINTS];
        for (int run = 0; run < 40; run++) {
            float[] noise = new float[SIZE];
            for (int i = 0; i < SIZE; i++) noise[i] = (float) random.nextGaussian() * .1f;
            spectrum.measure(noise, levels, null, null);
            for (int i = 0; i < sum.length; i++) sum[i] += levels[i] / 40;
        }
        assertEquals(9, sum[(int) Spectrum.point(8_000)] - sum[(int) Spectrum.point(1_000)], 1);
        spectrum.measure(new float[SIZE], levels, null, null);
        for (float level : levels) assertEquals(Spectrum.SILENCE, level);
    }

    private static float[] sine(double hertz, double amplitude) {
        float[] samples = new float[SIZE];
        for (int i = 0; i < SIZE; i++) samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * hertz * i / 44_100));
        return samples;
    }

    private static int loudest(float[] levels) {
        int loudest = 0;
        for (int i = 1; i < levels.length; i++) if (levels[i] > levels[loudest]) loudest = i;
        return loudest;
    }
}
