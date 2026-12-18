package io.groovebox.synth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FunkWahSynthTest {
    private static final int RATE = 44100;
    private static final int HELD = 12027;

    @Test
    void bothEnginesStopAtTheBoundaryAndSwitchWithoutRestartingTheNote() {
        var live = new LiveNovasawSynth(new FunkWahSynth());
        var reference = new WahSynth();
        live.compareWith(reference);
        var voice = live.voice(67, HELD, RATE);
        float[] a = live.render(67, HELD, RATE).copyMono();
        float[] b = reference.render(67, HELD, RATE).copyMono();
        assertEquals(HELD, a.length);
        assertEquals(0, a[HELD - 1], 1e-6);
        for (int i = 0; i < HELD; i++) {
            if (i == 2000) live.auditionReference(true);
            if (i == 7000) live.auditionReference(false);
            assertFalse(voice.finished());
            float actual = voice.next();
            if (i < 2000 || i > 7250) assertEquals(a[i], actual, 1e-6);
            if (i > 2250 && i < 7000) assertEquals(b[i], actual, 1e-6);
            if (i == 2000) assertEquals(a[i], actual, .002);
        }
        assertTrue(voice.finished());
    }

    @Test
    void eachRoutingControlChangesASoundingNote() {
        var patch = new FunkWahSynth().params();
        var r = patch.routing();
        for (var change : new SynthParams[]{
                patch.withRouting(r.withInterval(7)), patch.withRouting(r.withLevel(0)),
                patch.withRouting(r.withGate(.1f)), patch.withRouting(r.withDrive(SynthRouting.Drive.PRE)),
                patch.withRouting(r.withCurve(SynthRouting.Curve.EXP)), patch.withFilter(FilterKind.TWO_POLE),
                patch.withFilter(FilterKind.LADDER), patch.withShape(Saturation.SOFT)}) {
            var live = new LiveNovasawSynth(patch);
            var voice = live.voice(67, HELD, RATE);
            var original = new NovasawVoice(67, HELD, RATE, () -> patch);
            double difference = 0;
            for (int i = 0; i < HELD; i++) {
                if (i == 900) live.setParams(change);
                difference += Math.abs(voice.next() - original.next());
            }
            assertTrue(difference > 1, change.toString());
        }
        var tail = patch.withRouting(r.withRelease(SynthRouting.Release.TAIL));
        assertTrue(NovasawSynth.render(67, HELD, RATE, tail).frameCount() > HELD);
    }

    @Test
    void bandPassRejectsBothSidesOfTheCenterFrequency() {
        double center = power(1000);
        assertTrue(center > 10 * power(100));
        assertTrue(center > 10 * power(10000));
    }

    private static double power(int hz) {
        var filter = new NovasawDsp.LowpassFilter();
        double sum = 0;
        for (int i = 0; i < RATE / 10; i++) {
            float input = (float) Math.sin(i * 2 * Math.PI * hz / RATE);
            float output = filter.process(input, 1000, .6f, RATE, 1);
            sum += output * output;
        }
        return sum;
    }
}
