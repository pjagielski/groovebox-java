package io.groovebox.audio;

import java.util.Objects;

/**
 * A repeat over the whole mix that comes round with the loop rather than while a hand holds it: from
 * beat {@code at} of every {@code every} beats, for {@code length} of them, the first
 * {@code 1 / times} of a beat is heard {@code times} to the beat. It ends where the {@code every}
 * beats do at the latest, so a loop always begins with its own first beat.
 */
public record Fill(Kind kind, double times, double at, double length, double every) {
    /** The most repeats in a beat: a slice of a sixteenth of a beat, which is a buzz already. */
    public static final double MOST_TIMES = 16;
    /** The fewest: a slice of four beats. A stutter repeats a beat at most, as its memory is short. */
    public static final double FEWEST_TIMES = 0.25;

    /** What is repeated: the sound of the mix, tails and all, or the notes, which are struck again. */
    public enum Kind { STUTTER, BEAT_REPEAT }

    public Fill {
        Objects.requireNonNull(kind);
        if (!(every > 0) || !(at >= 0) || !(length >= 0) || !(times >= (kind == Kind.STUTTER ? 1 : FEWEST_TIMES))
                || times > MOST_TIMES) {
            throw new IllegalArgumentException("Not a fill: " + kind + " " + times + " times a beat from " + at
                    + " for " + length + " of " + every);
        }
    }

    /** How long the slice that is repeated is, in beats. */
    double slice() {
        return 1 / times;
    }

    /** The beat it ends at, counted as {@code at} is. */
    double end() {
        return Math.min(at + length, every);
    }
}
