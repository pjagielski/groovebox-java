package io.groovebox.audio;

/**
 * How loud a sound is at each pitch, from the lowest a room can play to where the ear gives up,
 * at {@link #POINTS} pitches as far apart as each other. The level at a pitch is that of all near
 * it, the less the further off and nothing past a sixth of an octave, in decibels under a sine at
 * full scale: so a note reads as loud as it is, and
 * a noise that is as loud in every octave is level, as an ear hears it.
 *
 * <p>It keeps what it works with, and so is for one thread. Two sounds are measured at once, for the
 * price of one: they are the real and the imaginary half of the same transform.
 */
public final class Spectrum {
    public static final int POINTS = 180;
    public static final double LOWEST = 20;
    public static final double HIGHEST = 16_000;
    /** What there is where there is nothing. */
    public static final float SILENCE = -120;
    private static final double BAND = Math.pow(2, 1 / 6.0);

    private final int size;
    private final double sampleRate;
    private final double[] window;
    private final double[] cos;
    private final double[] sin;
    private final double[] real;
    private final double[] imaginary;
    // the power in all the bins below each
    private final double[] below;
    // and the sum of those, to average it over any stretch at once
    private final double[] sums;

    /** For windows of {@code size} frames, a power of two. */
    public Spectrum(int size, double sampleRate) {
        if (Integer.bitCount(size) != 1 || size < 16) throw new IllegalArgumentException("Not a power of two: " + size);
        this.size = size;
        this.sampleRate = sampleRate;
        window = new double[size];
        cos = new double[size / 2];
        sin = new double[size / 2];
        for (int i = 0; i < size; i++) window[i] = .5 - .5 * Math.cos(2 * Math.PI * i / size);
        for (int i = 0; i < size / 2; i++) {
            cos[i] = Math.cos(2 * Math.PI * i / size);
            sin[i] = -Math.sin(2 * Math.PI * i / size);
        }
        real = new double[size];
        imaginary = new double[size];
        below = new double[size / 2 + 1];
        sums = new double[size / 2 + 1];
    }

    /** The pitch in hertz at {@code point}, which may be between two. */
    public static double hertz(double point) {
        return LOWEST * Math.pow(HIGHEST / LOWEST, point / (POINTS - 1));
    }

    /** Where {@code hertz} is among the points. */
    public static double point(double hertz) {
        return (POINTS - 1) * Math.log(hertz / LOWEST) / Math.log(HIGHEST / LOWEST);
    }

    /** Measures {@code first} and {@code second}, which may be null, into their {@link #POINTS} levels. */
    public void measure(float[] first, float[] firstLevels, float[] second, float[] secondLevels) {
        int shift = Integer.numberOfLeadingZeros(size) + 1;
        for (int i = 0; i < size; i++) {
            int to = Integer.reverse(i) >>> shift;
            real[to] = first[i] * window[i];
            imaginary[to] = second == null ? 0 : second[i] * window[i];
        }
        transform();
        levels(true, firstLevels);
        if (second != null) levels(false, secondLevels);
    }

    private void transform() {
        for (int half = 1; half < size; half *= 2) {
            int step = size / 2 / half;
            for (int start = 0; start < size; start += 2 * half) {
                for (int i = 0; i < half; i++) {
                    int a = start + i;
                    int b = a + half;
                    double c = cos[i * step];
                    double s = sin[i * step];
                    double re = real[b] * c - imaginary[b] * s;
                    double im = real[b] * s + imaginary[b] * c;
                    real[b] = real[a] - re;
                    imaginary[b] = imaginary[a] - im;
                    real[a] += re;
                    imaginary[a] += im;
                }
            }
        }
    }

    private void levels(boolean first, float[] levels) {
        // what a sine at full scale has, over the three bins the window spreads it to
        double full = 1.5 * (size / 4.0) * (size / 4.0);
        below[0] = 0;
        for (int bin = 0; bin < size / 2; bin++) {
            int mirror = size - bin & size - 1;
            // the two sounds come apart as the even and the odd half of the transform
            double re = first ? real[bin] + real[mirror] : imaginary[bin] + imaginary[mirror];
            double im = first ? imaginary[bin] - imaginary[mirror] : real[mirror] - real[bin];
            below[bin + 1] = below[bin] + (re * re + im * im) / 4 / full;
            sums[bin + 1] = sums[bin] + (below[bin] + below[bin + 1]) / 2;
        }
        for (int point = 0; point < POINTS; point++) {
            double bin = hertz(point) * size / sampleRate;
            // down low a sixth of an octave is less than a bin, and a note is never less than three
            double low = Math.min(bin / BAND, bin - 3);
            double high = Math.max(bin * BAND, bin + 3);
            // what is under a triangle with its top at the pitch: how much more there is below a
            // place in its upper half than below one in its lower, on the average
            double power = (sum(high) - sum(bin)) / (high - bin) - (sum(bin) - sum(low)) / (bin - low);
            levels[point] = power <= 1e-12 ? SILENCE : (float) (10 * Math.log10(power));
        }
    }

    // the power below each place up to one between two bins, each as wide as half way to the next
    private double sum(double bin) {
        // there is nothing below the first bin to add
        double at = Math.min(bin + .5, size / 2.0);
        if (at <= 0) return 0;
        int whole = Math.min((int) at, size / 2 - 1);
        double part = at - whole;
        return sums[whole] + part * (below[whole] + part * (below[whole + 1] - below[whole]) / 2);
    }
}
