package io.groovebox.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WavTapeTest {
    private static final int RATE = 1_000;

    @TempDir
    Path folder;

    private final AtomicLong clock = new AtomicLong();

    private static byte[] block(int frames, int value) {
        byte[] pcm = new byte[frames * 4];
        java.util.Arrays.fill(pcm, (byte) value);
        return pcm;
    }

    private byte[] played(Path file) throws Exception {
        try (AudioInputStream audio = AudioSystem.getAudioInputStream(file.toFile())) {
            assertEquals(RATE, audio.getFormat().getSampleRate());
            assertEquals(2, audio.getFormat().getChannels());
            assertEquals(16, audio.getFormat().getSampleSizeInBits());
            return audio.readAllBytes();
        }
    }

    @Test
    void blocksWrittenOneAfterAnotherAreAWavOfExactlyThoseBlocks() throws Exception {
        Path file = folder.resolve("tape.wav");
        try (WavTape tape = new WavTape(file, RATE, 2, clock::get)) {
            tape.write(block(10, 1), 40);
            tape.write(block(10, 2), 40);
        }

        byte[] expected = new byte[80];
        java.util.Arrays.fill(expected, 0, 40, (byte) 1);
        java.util.Arrays.fill(expected, 40, 80, (byte) 2);
        assertArrayEquals(expected, played(file));
    }

    @Test
    void aPauseIsOnTheTapeAsSilenceAsLongAsTheClockSaysItWas() throws Exception {
        Path file = folder.resolve("tape.wav");
        try (WavTape tape = new WavTape(file, RATE, 2, clock::get)) {
            tape.write(block(10, 1), 40);
            // half a second on the clock, of which ten frames were played
            clock.set(500_000_000);
            tape.write(block(10, 2), 40);
        }

        byte[] audio = played(file);
        assertEquals((500 + 10) * 4, audio.length, "the second block starts where the clock says");
        assertEquals(1, audio[39]);
        assertEquals(0, audio[40]);
        assertEquals(0, audio[500 * 4 - 1]);
        assertEquals(2, audio[500 * 4]);
    }

    @Test
    void aSessionRunningAheadOfTheClockIsNotPulledApart() throws Exception {
        Path file = folder.resolve("tape.wav");
        try (WavTape tape = new WavTape(file, RATE, 2, clock::get)) {
            // the device's queue fills at once: a hundred frames written in no time at all
            for (int i = 0; i < 10; i++) {
                tape.write(block(10, 1), 40);
            }
            // then the device drains it, and the writes fall in step with the clock, still ahead
            clock.set(60_000_000);
            tape.write(block(10, 1), 40);
        }

        assertEquals(110 * 4, played(file).length);
    }

    @Test
    void theFirstSoundStartsWhereTheClockSaysNotAtTheTopOfTheTape() throws Exception {
        Path file = folder.resolve("tape.wav");
        try (WavTape tape = new WavTape(file, RATE, 2, clock::get)) {
            clock.set(2_000_000_000);
            tape.write(block(10, 3), 40);
        }

        byte[] audio = played(file);
        assertEquals(2010 * 4, audio.length);
        assertEquals(3, audio[2000 * 4]);
    }
}
