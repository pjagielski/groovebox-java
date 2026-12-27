package io.groovebox.audio;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The tape a film take records to. Its clock stands still, so the tape holds only the blocks the
 * box played, with no silence for the second the window takes to come up. Sample zero is then
 * the moment Play was pressed, the same zero the take's frames count from.
 */
public final class FilmTape {
    private FilmTape() {
    }

    /** Starts a tape at {@code destination}, replacing a file already there. */
    public static WavTape open(Path destination, int sampleRate, int channels) throws IOException {
        return new WavTape(destination, sampleRate, channels, () -> 0L);
    }
}
