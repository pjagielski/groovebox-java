package io.groovebox.audio;

import java.util.Objects;
import java.util.SplittableRandom;

/** The grid and allowed subdivisions for the next Scatter step. */
public record ScatterTiming(Step step, Range range) {
    public static final ScatterTiming DEFAULT = new ScatterTiming(Step.EIGHTH, Range.TWO_TO_EIGHT);

    public ScatterTiming {
        Objects.requireNonNull(step);
        Objects.requireNonNull(range);
    }

    /** How often Scatter rolls for a repeat. */
    public enum Step {
        EIGHTH("1/8", 0.5), QUARTER("1/4", 1), HALF("1/2", 2);

        private final String label;
        private final double beats;

        Step(String label, double beats) {
            this.label = label;
            this.beats = beats;
        }

        public String label() { return label; }
        double beats() { return beats; }
    }

    /** Which divisions a triggered step can use. Fewer divisions make longer slices. */
    public enum Range {
        TWO_TO_EIGHT("2–8×", 2, 3, 4, 6, 8), TWO_TO_FOUR("2–4×", 2, 3, 4), TWO("2×", 2);

        private final String label;
        private final int[] divisions;

        Range(String label, int... divisions) {
            this.label = label;
            this.divisions = divisions;
        }

        public String label() { return label; }
        int pick(SplittableRandom random) { return divisions[random.nextInt(divisions.length)]; }
    }
}
