package io.groovebox.audio;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.LongSupplier;

/**
 * A WAV file of everything the box sent to the audio device while it ran: the same 16-bit blocks
 * the device was given, after the limiter. It is a tape, not a bounce: it keeps time by the
 * clock, so the stretches where nothing played are on it as silence, and a film of the window
 * taken over the same minutes lines up with it from the first frame to the last.
 *
 * <p>The audio thread writes to it, which an audio thread should not do to a file. It is asked
 * for by name when the box starts and is off otherwise, and a block a hundredth of a second long
 * goes into a buffer the device is already nine blocks behind.
 */
public final class WavTape implements AutoCloseable {
    private static final int HEADER_BYTES = 44;
    // How far the clock may run ahead of the tape before the difference is taken for a stop. A
    // session that is playing stays ahead of the clock by the device's queue, so only a real
    // pause gets this far behind.
    private static final double GAP_SECONDS = 0.05;

    private final RandomAccessFile file;
    private final int sampleRate;
    private final int frameBytes;
    private final LongSupplier nanos;
    private final long startedNanos;
    private long frames;
    private boolean closed;

    /** Starts a tape at {@code destination}, replacing a file already there; its time starts now. */
    public static WavTape open(Path destination, int sampleRate, int channels) throws IOException {
        if (destination.toAbsolutePath().getParent() != null) {
            Files.createDirectories(destination.toAbsolutePath().getParent());
        }
        return new WavTape(destination, sampleRate, channels, System::nanoTime);
    }

    WavTape(Path destination, int sampleRate, int channels, LongSupplier nanos) throws IOException {
        this.file = new RandomAccessFile(destination.toFile(), "rw");
        this.sampleRate = sampleRate;
        this.frameBytes = channels * 2;
        this.nanos = nanos;
        file.setLength(0);
        file.write(header(sampleRate, channels, 0));
        this.startedNanos = nanos.getAsLong();
    }

    /** The next {@code bytes} bytes of 16-bit audio, after as much silence as the clock says went by unplayed. */
    public synchronized void write(byte[] pcm, int bytes) {
        if (closed) {
            return;
        }
        try {
            long due = Math.round((nanos.getAsLong() - startedNanos) / 1e9 * sampleRate);
            if (due - frames > GAP_SECONDS * sampleRate) {
                file.write(new byte[(int) Math.min(Integer.MAX_VALUE, (due - frames) * frameBytes)]);
                frames = due;
            }
            file.write(pcm, 0, bytes);
            frames += bytes / frameBytes;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Fills in the length the header was written without; a tape that is not closed plays as empty. */
    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        ByteBuffer sizes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
        long dataBytes = Math.min(frames * frameBytes, 0xFFFF_FFFFL - HEADER_BYTES);
        file.seek(4);
        file.write(sizes.putInt(0, (int) (dataBytes + HEADER_BYTES - 8)).array());
        file.seek(40);
        file.write(sizes.putInt(0, (int) dataBytes).array());
        file.close();
    }

    private static byte[] header(int sampleRate, int channels, int dataBytes) {
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes()).putInt(dataBytes + HEADER_BYTES - 8).put("WAVE".getBytes());
        header.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) channels);
        header.putInt(sampleRate).putInt(sampleRate * channels * 2).putShort((short) (channels * 2));
        header.putShort((short) 16);
        header.put("data".getBytes()).putInt(dataBytes);
        return header.array();
    }
}
