package io.groovebox.ui;

/**
 * The master filter as the engine page reaches it: where it stands and a switch for it. The box
 * keeps it on its effects pad; the engine page only shows it and flips it.
 */
public interface MasterFilter {
    /** The filter's position, 0 to 1: below a half a low-pass, above a high-pass, a half is off. */
    double position();

    /** Turns the filter on if it is off, and off if it is on. */
    void toggle();

    /** What the switch does, as its tooltip says it. */
    String tells();
}
