package io.groovebox.ui;

import io.groovebox.session.Session;

/**
 * Where the playhead is in a bar of the jam, for the clocks the views draw: the bar and the
 * sixteenth. A view redraws when either moves, so both agree on how a beat is cut.
 */
public final class Playhead {
    /** The sixteenths of a bar, one to a pad of the box. */
    public static final int SIXTEENTHS = 16;
    private static final double SIXTEENTH_BEATS = (double) Session.BEATS_PER_BAR / SIXTEENTHS;

    private Playhead() {
    }

    /** The bar of the loop the playhead is in, or the first while nothing plays. */
    public static int bar(double beat) {
        return beat < 0 ? 0 : (int) Math.floor(beat / Session.BEATS_PER_BAR);
    }

    /** The sixteenth of the bar the playhead is on; -1 while nothing plays. */
    public static int sixteenth(double beat) {
        return beat < 0 ? -1 : (int) Math.floor((beat % Session.BEATS_PER_BAR) / SIXTEENTH_BEATS);
    }
}
