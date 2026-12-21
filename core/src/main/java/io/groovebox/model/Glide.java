package io.groovebox.model;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * Where one sounding note goes after it has started: at each step it glides to a new pitch, without
 * starting again. The steps are counted from the note's own start, in beats where a part is laid
 * out and in frames once the engine has a tempo to measure them with.
 */
public record Glide(List<Step> steps) {

    /** A note that stays on the pitch it starts on. */
    public static final Glide NONE = new Glide(List.of());

    /** At {@code at} after the note starts, the note glides to {@code midiNote}. */
    public record Step(double at, int midiNote) {
    }

    public Glide {
        steps = List.copyOf(steps);
    }

    public boolean isEmpty() {
        return steps.isEmpty();
    }

    /** The same glide with every step's time put through {@code measure}, from beats to frames say. */
    public Glide measured(DoubleUnaryOperator measure) {
        if (isEmpty()) {
            return this;
        }
        return new Glide(steps.stream().map(step -> new Step(measure.applyAsDouble(step.at()), step.midiNote()))
                .toList());
    }
}
