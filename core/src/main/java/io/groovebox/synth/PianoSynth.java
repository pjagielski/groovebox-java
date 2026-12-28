package io.groovebox.synth;

import io.groovebox.audio.Sample;

import java.util.Random;

/**
 * A piano, worked out string by string rather than sampled. A note is its partials, each a little
 * sharper than a whole multiple because a string is stiff, as loud as a felt hammer an eighth of the
 * way along the string leaves it, and gone the sooner the higher it is, which is what makes a piano
 * darken as it rings. Every key has three strings that are never quite in tune: together at first
 * and loud, then drifting apart, so a note falls away fast and then lingers.
 *
 * <p>On top of the strings is the knock of the hammer and the case, a few hundredths of a second that
 * tell a struck note from a plucked one. When the key is let go the damper falls, slower on the long
 * strings, and the highest keys have none, as on the instrument.
 *
 * <p>It is rendered whole and has no knobs of its own: how bright it is, is for the channel's filter.
 */
public final class PianoSynth implements PitchSynth {
    private static final int MOST_PARTIALS = 48;
    private static final double HIGHEST_PARTIAL_HZ = 12_000;
    // a sixty-decibel decay in the time constant of an exponential
    private static final double SIXTY_DB = Math.log(1000);
    /** How far each string is out of tune, in cents, and how much sooner than its partial it dies. */
    private static final double[] CENTS = {-0.6, 0.0, 0.8};
    private static final double[] HASTE = {2.2, 1.0, 0.45};
    private static final double[] SHARE = {0.45, 0.35, 0.20};
    private static final double HAMMER_AT = 1 / 8.0;
    private static final double STRIKE_SECONDS = 0.0015;
    // the level a note has over its first moments, whatever its key, near what the box's patches have
    private static final double LOUDNESS = 0.13;
    private static final double SETTLED_SECONDS = 0.25;
    private static final int FIRST_UNDAMPED = 90;

    @Override
    public Sample render(int midiNote, int frameCount, int sampleRate) {
        double tail = midiNote >= FIRST_UNDAMPED ? 1.2 : dampedSeconds(midiNote) * 1.2;
        int frames = Math.max(1, frameCount) + (int) (tail * sampleRate);
        double[][] ears = new double[2][frames];
        Random grain = new Random(midiNote * 7919L);
        strings(midiNote, sampleRate, ears, grain);
        double level = LOUDNESS / Math.max(1e-9, level(ears, (int) (SETTLED_SECONDS * sampleRate)));
        for (double[] ear : ears) {
            for (int frame = 0; frame < frames; frame++) {
                ear[frame] *= level;
            }
        }
        knock(midiNote, sampleRate, ears, grain);
        return Sample.stereo(released(ears[0], midiNote, frameCount, sampleRate),
                released(ears[1], midiNote, frameCount, sampleRate));
    }

    private static void strings(int midiNote, int sampleRate, double[][] ears, Random grain) {
        double pitch = 440 * Math.pow(2, (midiNote - 69) / 12.0);
        // how stiff the strings are: least in the middle, more in the wound bass and the short treble
        double stiffness = Math.exp(-0.0847 * midiNote - 5.82) + Math.exp(0.0926 * midiNote - 13.64);
        // the felt is on the string for a part of its swing, so it dulls the partials past this
        double felt = 900 + 1.3 * pitch;
        double highest = Math.min(HIGHEST_PARTIAL_HZ, sampleRate * 0.45);
        for (int partial = 1; partial <= MOST_PARTIALS; partial++) {
            double hertz = partial * pitch * Math.sqrt((1 + stiffness * partial * partial) / (1 + stiffness));
            if (hertz > highest) {
                break;
            }
            double loud = (0.08 + Math.abs(Math.sin(Math.PI * partial * HAMMER_AT)))
                    / Math.pow(partial, 0.7) / (1 + Math.pow(hertz / felt, 2));
            double dying = 0.55 * Math.sqrt(pitch / 220) + 7e-7 * hertz * hertz;
            // the soundboard sends each partial its own way, a little
            double side = (grain.nextDouble() - 0.5) * 0.7;
            double apart = (grain.nextDouble() - 0.5) * 0.9;
            for (int string = 0; string < CENTS.length; string++) {
                double tuned = hertz * Math.pow(2, CENTS[string] / 1200);
                double each = loud * SHARE[string];
                add(ears[0], each * (1 - side), tuned, 0, dying * HASTE[string], sampleRate);
                add(ears[1], each * (1 + side), tuned, apart, dying * HASTE[string], sampleRate);
            }
        }
        int strike = Math.max(1, (int) (STRIKE_SECONDS * sampleRate));
        for (double[] ear : ears) {
            for (int frame = 0; frame < Math.min(strike, ear.length); frame++) {
                ear[frame] *= 0.5 - 0.5 * Math.cos(Math.PI * frame / strike);
            }
        }
    }

    /** A dying sine added to {@code out}, turned round by one multiplication a frame. */
    private static void add(double[] out, double loud, double hertz, double phase, double dying, int sampleRate) {
        double turn = 2 * Math.PI * hertz / sampleRate;
        double kept = Math.exp(-dying / sampleRate);
        double cos = Math.cos(turn) * kept;
        double sin = Math.sin(turn) * kept;
        double x = loud * Math.cos(phase);
        double y = loud * Math.sin(phase);
        for (int frame = 0; frame < out.length; frame++) {
            out[frame] += y;
            double next = x * cos - y * sin;
            y = x * sin + y * cos;
            x = next;
            if (Math.abs(x) + Math.abs(y) < 1e-7) {
                return;
            }
        }
    }

    /** The hammer's felt, a puff of dull noise, and the case under it, two low thuds. */
    private static void knock(int midiNote, int sampleRate, double[][] ears, Random grain) {
        double dull = 1 - Math.exp(-2 * Math.PI * 1_800 / sampleRate);
        int length = Math.min(ears[0].length, (int) (0.06 * sampleRate));
        // heard more on the short strings, which have less sound of their own to cover it
        double felt = 0.05 + 0.0008 * Math.max(0, midiNote - 40);
        for (double[] ear : ears) {
            double low = 0;
            double lower = 0;
            for (int frame = 0; frame < length; frame++) {
                double seconds = frame / (double) sampleRate;
                low += (grain.nextDouble() * 2 - 1 - low) * dull;
                lower += (low - lower) * dull * 0.1;
                ear[frame] += felt * (low - lower) * Math.exp(-seconds / 0.008) * Math.min(1, seconds / 0.0008);
            }
            add(ear, 0.018, 98, 0, 38, sampleRate);
            add(ear, 0.012, 187, 0, 55, sampleRate);
        }
    }

    private static float[] released(double[] ear, int midiNote, int held, int sampleRate) {
        float[] out = new float[ear.length];
        double kept = Math.exp(-SIXTY_DB / (dampedSeconds(midiNote) * sampleRate));
        double damper = 1;
        int fade = Math.max(1, Math.min(ear.length, sampleRate / 100));
        for (int frame = 0; frame < out.length; frame++) {
            if (frame >= held && midiNote < FIRST_UNDAMPED) {
                damper *= kept;
            }
            double end = Math.min(1, (out.length - frame) / (double) fade);
            out[frame] = (float) (ear[frame] * damper * end);
        }
        return out;
    }

    /** How long a damper takes to quiet a string by sixty decibels: longer on the long ones. */
    private static double dampedSeconds(int midiNote) {
        return 0.28 + 0.5 * Math.pow(2, -(midiNote - 33) / 14.0);
    }

    private static double level(double[][] ears, int frames) {
        int until = Math.min(frames, ears[0].length);
        double sum = 0;
        for (double[] ear : ears) {
            for (int frame = 0; frame < until; frame++) {
                sum += ear[frame] * ear[frame];
            }
        }
        return Math.sqrt(sum / (2 * until));
    }
}
