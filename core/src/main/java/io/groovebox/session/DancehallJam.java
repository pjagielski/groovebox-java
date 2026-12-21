package io.groovebox.session;

import io.groovebox.model.Note;
import io.groovebox.model.Voice;
import io.groovebox.synth.DelaySync;
import io.groovebox.synth.Waveform;

import java.util.ArrayList;
import java.util.List;

/**
 * The third demo in the box's title bar: two chords and a kick that counts three, three, two.
 * Gm7 for two bars and C9 for two, twice round at 100 over the dancehall pattern. The C chord's
 * E natural is what makes the G minor Dorian, and brighter than a minor key usually is.
 *
 * <p>Everything hangs on the kick's three-three-two. The bass plays on the kick's four steps and
 * uses the last of them to walk to wherever the next bar starts. The keys stab the off-beats the
 * kick leaves alone. The lead says three plucked notes, the first two on the kick and the third
 * on the snare, and then rests: its echo comes back every three sixteenths, so the rests are
 * filled with the same three the kick is counting.
 */
public final class DancehallJam {
    static final String LEAD_SYNTH = "pluck";
    static final String KEYS_SYNTH = "chords";
    static final String BASS_SYNTH = "sub";
    static final String DRUMS = "dancehall";
    static final double BPM = 100;
    static final int BARS = 8;

    // What the lead may play in each bar: the chord's notes, from the root up.
    static final int[][] CHORDS = {
            {67, 70, 74, 77},     // Gm7: G B♭ D F
            {67, 70, 74, 77},
            {72, 76, 79, 82, 86}, // C9: C E G B♭ D
            {72, 76, 79, 82, 86},
    };
    // The stabs: one note moves between the two chords, the F of Gm7 down to the E of C9.
    static final int[][] STABS = {
            {65, 70, 74}, // F B♭ D
            {65, 70, 74},
            {64, 70, 74}, // E B♭ D
            {64, 70, 74},
    };
    // The kick's own steps, so the bass and the kick are one hit.
    static final int[] KICK_STEPS = {0, 3, 8, 11};
    // The bass, a bar a row, a note for each kick: the root twice, a note of the chord, and then
    // a step towards the next bar's root. G1 and C2 are the roots.
    static final int[][] BASS = {
            {31, 31, 34, 38}, // G G B♭ D, the fifth falling back to G
            {31, 31, 34, 35}, // G G B♭ B, up by semitones into C
            {36, 36, 40, 38}, // C C E D
            {36, 36, 34, 33}, // C C B♭ A, down by steps into G
    };
    // The lead, a bar a row: the sixteenth, the pitch and the length in sixteenths of each note.
    // A phrase is three notes, and the bar after the first chord's phrase is the echo's. The
    // second time round starts at the top and comes down, and the last bar walks home on the
    // second half of the kick.
    static final int[][][] LINE = {
            {{0, 74, 2}, {3, 77, 2}, {6, 79, 4}},  // Gm7  D F G
            {},
            {{0, 76, 2}, {3, 79, 2}, {6, 82, 4}},  // C9   E G B♭
            {{11, 79, 2}, {14, 76, 2}},            // C9   G E, down into the B♭
            {{0, 82, 2}, {3, 79, 2}, {6, 77, 4}},  // Gm7  B♭ G F
            {},
            {{0, 79, 2}, {3, 76, 2}, {6, 74, 4}},  // C9   G E D
            {{8, 76, 2}, {11, 74, 2}, {14, 72, 2}}, // C9  E D C
    };
    // how long a stab is held, in beats: under a third of the eighth it sits on
    static final double STAB = 0.16;

    private DancehallJam() {
    }

    /** Starts {@code session} on the demo: the drums, the lead, the keys and the bass, nothing to undo. */
    public static void startIn(Session session) {
        Instrument lead = Instrument.of(LEAD_SYNTH);
        lead.setMidi(0, 74, 64);
        // the patches as they were turned on the box by ear, not as they come: three squares
        // driven hard through a resonant filter, a little crushed. The echo is on the dotted
        // eighth, three sixteenths, the kick's own count, and with the room it is more than half
        // of what is heard
        DemoJam.tune(lead, DelaySync.DOTTED_EIGHTH, params -> params
                        .withWaveform(Waveform.SQUARE).withVoices(3).withDetune(12.2f)
                        .withCutoff(1104f).withResonance(0.70f).withFilterEnvAmount(3877f)
                        .withDrive(1.29f),
                effects -> effects
                        .withDelayMix(0.554f).withDelayFeedback(0.44f)
                        .withReverbSize(0.6f).withReverbMix(0.517f).withCrush(0.172f));
        Instrument keys = Instrument.of(KEYS_SYNTH);
        keys.setMidi(1, 74, 64);
        // the stab the hip-hop demo was given by ear, five saws through a filter that rings, but
        // without its slap of an echo: an off-beat stab has to stop before the next beat
        DemoJam.tune(keys, DelaySync.FREE, params -> params
                        .withVoices(5).withDetune(15.33f).withSustain(0.639f).withRelease(0.09f)
                        .withCutoff(2563f).withResonance(0.7125f).withFilterEnvAmount(798.4f)
                        .withDrive(0.054f),
                effects -> effects
                        .withReverbSize(0.45f).withReverbMix(0.2f)
                        .withDuck(0.4f, 200).withCrush(0.1f));
        Instrument bass = Instrument.of(BASS_SYNTH);
        bass.setMidi(2, 74, 64);
        // still round and low, because this bass is a line, but spread a little wider and driven
        // until it growls, so it is heard on small speakers too. It plays with the kick, so it
        // does not duck under it
        DemoJam.tune(bass, DelaySync.FREE, params -> params
                        .withVoices(6).withDetune(18.39f).withCutoff(862f).withDrive(0.824f),
                effects -> effects.withCrush(0.078f));

        TrackList tracks = TrackList.drumsOnly();
        tracks.add(new StudioTrack.Melody("Lead", 1.19f, false, new MelodySource.OwnNotes(lead(), null), lead));
        tracks.add(new StudioTrack.Melody("Keys", 0.564f, false, new MelodySource.OwnNotes(keys(), null), keys));
        tracks.add(new StudioTrack.Melody("Bass", 1.2f, false, new MelodySource.OwnNotes(bass(), null), bass));
        tracks.select(0);
        session.startWith(tracks, Sounds.resolveSynth(LEAD_SYNTH), Sounds.drumPatterns().get(DRUMS), BPM, BARS);
        // what the chord field can name of them: it knows sevenths, not ninths
        session.setChords("Gm7 Gm7 C7 C7");
    }

    static List<Note> keys() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            for (int beat = 0; beat < Session.BEATS_PER_BAR; beat++) {
                // the off-beats of two and four are the ones the snare is on, and the loud ones
                float velocity = beat % 2 == 1 ? 0.8f : 0.6f;
                for (int pitch : STABS[bar % STABS.length]) {
                    notes.add(new Note(bar * Session.BEATS_PER_BAR + beat + 0.5, new Voice.Pitch(pitch),
                            STAB, velocity));
                }
            }
        }
        return notes;
    }

    static List<Note> bass() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            int[] line = BASS[bar % BASS.length];
            for (int i = 0; i < KICK_STEPS.length; i++) {
                // held until just before the next kick, the last one until just before the bar ends
                int until = i + 1 < KICK_STEPS.length ? KICK_STEPS[i + 1] : 16;
                notes.add(new Note(at(bar, KICK_STEPS[i]), new Voice.Pitch(line[i]),
                        (until - KICK_STEPS[i]) * 0.25 - 0.1, i % 2 == 0 ? 0.9f : 0.75f));
            }
        }
        return notes;
    }

    static List<Note> lead() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            int[][] line = LINE[bar];
            for (int i = 0; i < line.length; i++) {
                // let go a little before its length is up, so two notes in a row are two notes;
                // the one that starts a phrase is the one that is leaned on
                notes.add(new Note(at(bar, line[i][0]), new Voice.Pitch(line[i][1]),
                        line[i][2] * 0.25 - 0.05, i == 0 ? 0.85f : 0.7f));
            }
        }
        return notes;
    }

    /** Where sixteenth {@code step} of {@code bar} falls. */
    private static double at(int bar, int step) {
        return bar * Session.BEATS_PER_BAR + step * 0.25;
    }
}
