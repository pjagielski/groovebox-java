package io.groovebox.synth;

/**
 * The second saw, the filter's share of the note, the order of the voice's output stages, and how
 * far a note's velocity reaches its filter. With {@code accent} at 0 velocity is only loudness;
 * turned up, a hard note opens the filter further and a soft one less far, which is what a 303's
 * accent does. {@code glideSeconds} is how long a slide takes to all but reach its note.
 */
public record SynthRouting(int interval, float level, float filterGate, Drive drive, Release release, Curve curve,
                           float accent, float glideSeconds) {
    /** Where the waveshaper sits relative to the filter. */
    public enum Drive { PRE, POST }

    /** Whether release follows the note or fades the output inside its last frames. */
    public enum Release { TAIL, FADE }

    /** The filter can sweep at a constant rate or follow the usual exponential envelope. */
    public enum Curve { EXP, LINEAR }

    /** A 303's slide: some sixty milliseconds to the new note, whatever the interval. */
    public static final float GLIDE_SECONDS = 0.06f;

    public static final SynthRouting DEFAULT = new SynthRouting(0, 0, 1, Drive.PRE, Release.TAIL, Curve.EXP);

    /** A routing with no accent: velocity is only how loud a note is. */
    public SynthRouting(int interval, float level, float filterGate, Drive drive, Release release, Curve curve) {
        this(interval, level, filterGate, drive, release, curve, 0, GLIDE_SECONDS);
    }

    public SynthRouting {
        if (interval < -24 || interval > 24 || !(level >= 0 && level <= 1)
                || !(filterGate > 0 && filterGate <= 1) || drive == null || release == null || curve == null
                || !(accent >= 0 && accent <= 1) || !(glideSeconds > 0 && glideSeconds <= 2)) {
            throw new IllegalArgumentException("Invalid oscillator or filter routing");
        }
    }

    public SynthRouting withInterval(int semitones) {
        return new SynthRouting(semitones, level, filterGate, drive, release, curve, accent, glideSeconds);
    }

    public SynthRouting withLevel(float gain) {
        return new SynthRouting(interval, gain, filterGate, drive, release, curve, accent, glideSeconds);
    }

    public SynthRouting withGate(float fraction) {
        return new SynthRouting(interval, level, fraction, drive, release, curve, accent, glideSeconds);
    }

    public SynthRouting withDrive(Drive position) {
        return new SynthRouting(interval, level, filterGate, position, release, curve, accent, glideSeconds);
    }

    public SynthRouting withRelease(Release mode) {
        return new SynthRouting(interval, level, filterGate, drive, mode, curve, accent, glideSeconds);
    }

    public SynthRouting withCurve(Curve next) {
        return new SynthRouting(interval, level, filterGate, drive, release, next, accent, glideSeconds);
    }

    /**
     * How far a note's velocity sends its filter envelope, from 0 to 1. At 1 a note at full
     * velocity sweeps twice as far as one at half, and a silent one not at all.
     */
    public SynthRouting withAccent(float amount) {
        return new SynthRouting(interval, level, filterGate, drive, release, curve, amount, glideSeconds);
    }

    /** The same routing with a slide that takes {@code seconds} to arrive. */
    public SynthRouting withGlide(float seconds) {
        return new SynthRouting(interval, level, filterGate, drive, release, curve, accent, seconds);
    }

    /** What velocity {@code velocity} makes of the filter envelope's sweep: 1 leaves it as set. */
    public float accentScale(float velocity) {
        return Math.max(0, 1 + accent * (2 * velocity - 1));
    }
}
