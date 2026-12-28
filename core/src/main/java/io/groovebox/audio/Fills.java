package io.groovebox.audio;

import java.util.List;

/**
 * The {@link Fill}s of a jam. The engine takes them with the jam's loop and reads what is in them on
 * every block, so a fill changed here is heard in the loop under way, while a new jam's own fills wait
 * for its loop. Safe from any thread.
 */
public final class Fills {
    /** No fills, for a jam that has none. */
    static final Fills NONE = new Fills();

    private volatile List<Fill> now = List.of();

    /** The fills from the next block on. */
    public void set(List<Fill> next) {
        if (this == NONE) {
            throw new IllegalStateException("A jam with no fills has nowhere to put them");
        }
        now = List.copyOf(next);
    }

    public List<Fill> now() {
        return now;
    }
}
