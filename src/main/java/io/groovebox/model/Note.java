package io.groovebox.model;

import java.util.Objects;

/**
 * One note of a part: when it starts and how long it is held, in beats, what sounds, and how hard.
 * A note with {@code slide} set is played the way a 303 plays a slide step: it holds on into the
 * note after it and glides there, so the next note is reached without an attack of its own. See
 * {@link Slides}.
 */
public record Note(double beat, Voice voice, double durationBeats, float velocity, Envelope envelope,
                   boolean slide) {

    public Note(double beat, Voice voice, double durationBeats, float velocity) {
        this(beat, voice, durationBeats, velocity, Envelope.NONE);
    }

    public Note(double beat, Voice voice, double durationBeats, float velocity, Envelope envelope) {
        this(beat, voice, durationBeats, velocity, envelope, false);
    }

    public Note {
        Objects.requireNonNull(voice, "voice");
        Objects.requireNonNull(envelope, "envelope");
        if (beat < 0.0) {
            throw new IllegalArgumentException("Beat cannot be negative");
        }
        if (durationBeats <= 0.0) {
            throw new IllegalArgumentException("Duration must be positive");
        }
        if (!Float.isFinite(velocity) || velocity < 0.0f || velocity > 1.0f) {
            throw new IllegalArgumentException("Velocity must be between 0 and 1");
        }
    }

    /** The same note, sliding into the next one or not. */
    public Note withSlide(boolean next) {
        return new Note(beat, voice, durationBeats, velocity, envelope, next);
    }
}
