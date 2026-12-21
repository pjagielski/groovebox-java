package io.groovebox.synth;

import io.groovebox.model.Glide;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccentTest {
    private static final int RATE = 44_100;
    private static final SynthParams ACID = new AcidBassSynth().params().withVoices(1).withSub(0);

    private static float[] struck(SynthParams params, float velocity) {
        var voice = new NovasawVoice(43, RATE / 4, RATE, () -> params, Glide.NONE, velocity);
        float[] sound = new float[RATE / 4];
        for (int i = 0; i < sound.length; i++) sound[i] = voice.next();
        return sound;
    }

    /** Where the first 60 ms of the note's spectrum balances, from a plain DFT of it: its brightness. */
    private static double centroid(float[] sound) {
        int n = RATE * 60 / 1000;
        double weighted = 0, total = 0;
        for (int bin = 1; bin < n / 2; bin += 2) {
            double re = 0, im = 0;
            for (int i = 0; i < n; i++) {
                double angle = 2 * Math.PI * bin * i / n;
                re += sound[i] * Math.cos(angle);
                im -= sound[i] * Math.sin(angle);
            }
            double power = re * re + im * im;
            weighted += power * bin * (double) RATE / n;
            total += power;
        }
        return weighted / total;
    }

    @Test
    void withoutAccentVelocityLeavesTheSoundAlone() {
        assertArrayEquals(struck(ACID, .5f), struck(ACID, 1f));
        float[] rendered = NovasawSynth.render(43, RATE / 4, RATE, ACID).copyMono();
        assertArrayEquals(java.util.Arrays.copyOf(rendered, RATE / 4), struck(ACID, .5f));
    }

    @Test
    void anAccentedNoteOpensTheFilterFurtherThanASoftOne() {
        var accented = ACID.withRouting(ACID.routing().withAccent(1));
        // twice the sweep on a G at 98 Hz: some 14% brighter over the note's first 60 ms
        assertTrue(centroid(struck(accented, 1f)) > 1.1 * centroid(struck(accented, .5f)));
        assertArrayEquals(struck(ACID, .5f), struck(accented, .5f), "half velocity is where accent is neutral");
    }

    @Test
    void theAccentScalesTheSweepAroundHalfVelocity() {
        var routing = SynthRouting.DEFAULT.withAccent(1);
        assertEquals(2f, routing.accentScale(1));
        assertEquals(1f, routing.accentScale(.5f));
        assertEquals(0f, routing.accentScale(0));
        assertEquals(1f, SynthRouting.DEFAULT.accentScale(1));
        assertEquals(.6f, SynthRouting.DEFAULT.withAccent(.6f).withLevel(.3f).accent());
    }

    @Test
    void theNewKnobsMoveOnlyTheirOwnSetting() {
        assertEquals(ACID.withKeyTrack(5).keyTrackHzPerSemitone(), 5f);
        assertEquals(ACID.withVibrato(12).vibratoCents(), 12f);
        assertEquals(ACID.withMotion(.4f).motion(), .4f);
        assertEquals(ACID.withKeyTrack(5).withKeyTrack(ACID.keyTrackHzPerSemitone()), ACID);
        assertEquals(ACID.withVibrato(12).withVibrato(ACID.vibratoCents()), ACID);
        assertEquals(ACID.withMotion(.4f).withMotion(ACID.motion()), ACID);
        assertEquals(3f, ACID.withVibratoRate(3).motionRateHz());
        assertEquals(ACID.withVibratoRate(3).withVibratoRate(ACID.motionRateHz()), ACID);
        assertEquals(.2f, ACID.routing().withGlide(.2f).glideSeconds());
        assertEquals(SynthRouting.GLIDE_SECONDS, SynthRouting.DEFAULT.withAccent(1).glideSeconds());
        assertEquals(.7f, EffectParams.DEFAULT.withReverbDamping(.7f).reverbDamping());
        assertEquals(DelayMode.TAPE, EffectParams.DEFAULT.withDelayMode(DelayMode.TAPE).delayMode());
        assertEquals(.3f, EffectParams.DEFAULT.withDelayTone(.3f).delayTone());
        assertEquals(EffectParams.DEFAULT, EffectParams.DEFAULT.withDelayTone(.3f)
                .withDelayTone(EffectParams.DEFAULT.delayTone()));
    }
}
