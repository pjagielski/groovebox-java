package io.groovebox.ui;

import java.util.ArrayList;
import java.util.List;

/** Finds each label of a drawing a place of its own: where it is wanted, or as little lower as clears the others. */
final class LabelRows {
    private record Label(double x, double y, double width) { }

    private final double height;
    private final List<Label> taken = new ArrayList<>();

    /** For labels {@code height} apart. */
    LabelRows(double height) { this.height = height; }

    /** Where a label wanted at {@code x} and {@code y} goes, and keeps the place. */
    double place(double x, double y, double width) {
        // one pass from the top down is enough, as a label only ever moves down past those above it
        taken.sort((a, b) -> Double.compare(a.y, b.y));
        double line = y;
        for (Label other : taken) {
            boolean beside = x < other.x + other.width && other.x < x + width;
            if (beside && Math.abs(line - other.y) < height) line = other.y + height;
        }
        taken.add(new Label(x, line, width));
        return line;
    }
}
