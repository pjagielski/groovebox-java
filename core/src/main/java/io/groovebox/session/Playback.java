package io.groovebox.session;

import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.NoteListener;
import io.groovebox.audio.SampleBank;
import io.groovebox.midi.ExternalMidiOutput;

import javax.sound.sampled.LineUnavailableException;
import java.util.Objects;
import java.util.function.Supplier;
import java.nio.file.Path;
import java.io.IOException;
import javax.sound.sampled.UnsupportedAudioFileException;

/**
 * Play and stop for a jam, and the audio device behind them. Stopping lets the last notes,
 * repeats and reverb die away on their own rather than cutting them, and keeps the device: the
 * session goes on playing silence, and a sound asked for while the jam is stopped — a key of the
 * roll, a slice — goes through it. Play starts the jam on that same session. On Windows a line
 * plays nothing for a third of a second after it starts, so a jam that opened its own was heard
 * that late; {@link #warm} opens the device before the first Play for the same reason.
 *
 * <p>Also where the tracks that go out to an external synth are sent: whatever device is connected
 * when a note is due, or nowhere. Connecting and disconnecting happen while the jam plays.
 */
public final class Playback {
    private final AudioEngine engine;
    private final Supplier<AudioEngine.Jam> jam;
    // the jam playing; null while it is stopped
    private AudioEngine.LiveSession live;
    // a jam stopped on a session with another buffer than the one asked for now, its tails left to
    // die away until the next one starts; the next starts on a session with the new buffer
    private AudioEngine.LiveSession ringing;
    // the session the jam starts on, playing no loop: for sounds asked for while the jam is stopped
    private AudioEngine.LiveSession idle;
    private AudioEngine.OutputBuffer outputBuffer = AudioEngine.DEFAULT_OUTPUT_BUFFER;
    // read by the thread that sends notes out as well as set here, so always the output as it is now
    private volatile ExternalMidiOutput midi;
    private double externalLatencyMillis;

    public Playback(AudioEngine engine, Supplier<AudioEngine.Jam> jam) {
        this.engine = engine;
        this.jam = jam;
    }

    public boolean playing() {
        return live != null;
    }

    /** Loads all files before replacing the kit, leaving the current sounds intact if a file fails. */
    public SampleBank loadDrumKit(Path directory) throws IOException, UnsupportedAudioFileException {
        SampleBank kit = SampleBank.loadKit(directory, AudioEngine.DEFAULT_SAMPLE_RATE);
        useDrumKit(kit);
        return kit;
    }

    /** A prepared kit replaces the drum sounds without changing the jam or the MIDI connection. */
    public void useDrumKit(SampleBank kit) {
        engine.setSampleBank(kit);
        takeNow();
    }

    /** The jam as it plays, for where it is and for the effects played over it; null while stopped. */
    public AudioEngine.LiveSession live() {
        return live;
    }

    /** The buffer to request the next time the jam or a pad audition opens an output line. */
    public AudioEngine.OutputBuffer outputBuffer() {
        return outputBuffer;
    }

    /**
     * The buffer the jam plays with from the next Play on: an idle session is opened again with it
     * at once, so that Play is not the one to wait for the device.
     */
    public void setOutputBuffer(AudioEngine.OutputBuffer buffer) {
        if (outputBuffer == buffer) {
            return;
        }
        outputBuffer = Objects.requireNonNull(buffer, "output buffer");
        if (idle != null) {
            idle.close();
            idle = null;
            try {
                warm();
            } catch (LineUnavailableException busy) {
                // then the next Play or audition opens it, and says so if it still cannot
            }
        }
    }

    /**
     * Opens the audio device now, playing silence, so that the first Play is heard at once. Nothing
     * if it is open already.
     */
    public void warm() throws LineUnavailableException {
        if (live == null) {
            idleSession();
        }
    }

    /** Starts the jam from its first beat; nothing happens if it is already playing. */
    public void play() throws LineUnavailableException {
        if (live != null) {
            return;
        }
        if (ringing != null) {
            // a tail from the last stop is still sounding; it makes way for the new jam
            ringing.close();
            ringing = null;
        }
        live = idleSession();
        idle = null;
        live.setExternalLatencyMillis(externalLatencyMillis);
        live.start();
    }

    /** The jam stops, but its last notes, repeats and reverb are left to die away on their own. */
    public void stop() {
        if (live == null) {
            return;
        }
        if (live.outputBuffer() == outputBuffer) {
            live.stop();
            idle = live;
        } else {
            // a new buffer was asked for while it played: this one rings out and the next Play opens one
            live.release();
            ringing = live;
        }
        live = null;
    }

    /** The session the jam starts on, opened now if there is none that can start it. */
    private AudioEngine.LiveSession idleSession() throws LineUnavailableException {
        if (idle != null && !idle.canStart()) {
            idle.close();
            idle = null;
        }
        if (idle == null) {
            idle = engine.openIdle(jam, toMidi(), outputBuffer);
        }
        return idle;
    }

    /**
     * What a sound asked for is heard through: the jam's own session while it plays, or the one it
     * starts on, opened now if it is not open yet.
     */
    public AudioEngine.LiveSession listening() throws LineUnavailableException {
        return live != null ? live : idleSession();
    }

    /**
     * The drums and loops of the jam as it is now, heard at once rather than from the next loop:
     * for a pad or a knob, which a hand plays rather than writes. Nothing while stopped, when the
     * next Play starts from the jam as it is anyway.
     */
    public void takeNow() {
        if (live != null) {
            live.takeNow();
        }
    }

    /** How far ahead of the beat notes go out, so an external synth sounds with the drums. */
    public void setExternalLatencyMillis(double millis) {
        externalLatencyMillis = millis;
        if (live != null) {
            live.setExternalLatencyMillis(millis);
        }
    }

    /** The external synth's device, or null while none is connected. */
    public ExternalMidiOutput midi() {
        return midi;
    }

    /** Opens the first MIDI device whose name has {@code device} in it, in place of any open now. */
    public ExternalMidiOutput connect(String device, int channel) throws Exception {
        ExternalMidiOutput next = ExternalMidiOutput.open(device, channel, 0);
        ExternalMidiOutput before = midi;
        midi = next;
        if (before != null) {
            before.close();
        }
        return next;
    }

    public void disconnect() {
        ExternalMidiOutput output = midi;
        midi = null;
        if (output != null) {
            output.close();
        }
    }

    /** Give the audio device to another session without losing this one's MIDI connection. */
    public void silence() {
        stop();
        if (ringing != null) {
            ringing.close();
            ringing = null;
        }
        if (idle != null) {
            idle.close();
            idle = null;
        }
    }

    /** Everything let go of: the jam, its tail, the idle session and the MIDI device. */
    public void close() {
        silence();
        disconnect();
    }

    private NoteListener toMidi() {
        return new NoteListener() {
            @Override
            public void noteOn(int toChannel, int midiNote, int velocity) {
                ExternalMidiOutput output = midi;
                if (output != null) {
                    output.noteOn(toChannel, midiNote, velocity);
                }
            }

            @Override
            public void noteOff(int toChannel, int midiNote) {
                ExternalMidiOutput output = midi;
                if (output != null) {
                    output.noteOff(toChannel, midiNote);
                }
            }
        };
    }
}
