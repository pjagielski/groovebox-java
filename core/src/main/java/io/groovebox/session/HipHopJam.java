package io.groovebox.session;

import io.groovebox.model.Note;
import io.groovebox.model.Voice;
import io.groovebox.synth.DelaySync;
import io.groovebox.synth.Waveform;

import java.util.ArrayList;
import java.util.List;

/**
 * The second demo in the box's title bar: slow and sparse where {@link DemoJam} dances. Three
 * plain chords in C minor, Cm Cm Fm G7, twice round at 92 over the hip-hop pattern, and every
 * part does one simple thing. The keys stab short triads on every eighth and lean on the
 * off-beats. The bass plays where the kick plays and jumps an octave, or steps to the next
 * root, at the end of the bar. The lead says three notes with the kick and then stops: most of
 * its two bars are rests, and what is heard in them is its own echo and a long room.
 *
 * <p>Nothing here needs a rich chord to sound right. The sounds are the ones turned on the box by
 * ear: a hollow, dark lead that is mostly echo, keys that ping and duck under the kick, and a
 * square bass with a bite at the front of each note.
 */
public final class HipHopJam {
    static final String KEYS_SYNTH = "chords";
    static final String BASS_SYNTH = "sub";
    static final String LEAD_SYNTH = "anthem";
    static final String DRUMS = "hip-hop";
    static final double BPM = 92;
    static final int BARS = 8;

    // What the lead may play in each bar: the chord with its seventh, from the root up.
    static final int[][] CHORDS = {
            {72, 75, 79, 82}, // Cm7: C E♭ G B♭
            {72, 75, 79, 82},
            {77, 80, 84, 87}, // Fm7: F A♭ C E♭
            {79, 83, 86, 89}, // G7: G B D F
    };
    // The stabs: three notes high on the keyboard, the root left to the bass in the last bar so
    // the seventh can pull down into the E flat the loop starts on.
    static final int[][] STABS = {
            {67, 72, 75}, // G C E♭
            {67, 72, 75},
            {68, 72, 77}, // A♭ C F
            {65, 71, 74}, // F B D
    };
    // each bar's root for the bass: C2 C2 F1 G1
    private static final int[] ROOTS = {36, 36, 29, 31};
    // The kick's own steps, so the bass and the kick are one hit.
    private static final int[] BASS_STEPS = {0, 6, 8};
    private static final int TURN_STEP = 14;
    // The lead, a bar a row: the sixteenth, the pitch and the length in sixteenths of each note.
    // A phrase is three notes on the kick's steps, and the bar after the first chord's phrase is
    // left empty. The G7 the first time round only picks up into the second, which starts a sixth
    // higher and comes down to where the loop began.
    static final int[][][] LINE = {
            {{0, 79, 3}, {6, 82, 2}, {8, 84, 3}}, // Cm7  G B♭ C
            {},
            {{0, 80, 3}, {6, 77, 2}, {8, 80, 3}}, // Fm7  A♭ F A♭
            {{12, 83, 2}, {14, 86, 2}},           // G7   B D, into the E♭
            {{0, 87, 3}, {6, 84, 2}, {8, 82, 3}}, // Cm7  E♭ C B♭
            {},
            {{0, 84, 3}, {6, 80, 2}, {8, 77, 3}}, // Fm7  C A♭ F
            {{0, 86, 3}, {6, 83, 2}, {8, 79, 3}}, // G7   D B G
    };
    // how long a stab is held, in beats: under a third of the eighth it sits on
    static final double STAB = 0.16;

    private HipHopJam() {
    }

    /** Starts {@code session} on the demo: the drums, the lead, the keys and the bass, nothing to undo. */
    public static void startIn(Session session) {
        // the patches as they were turned on the box by ear, not as they come
        Instrument lead = Instrument.of(LEAD_SYNTH);
        lead.setMidi(2, 74, 64);
        // five squares spread wide and driven behind a filter that is all but shut and opens on
        // each note: hollow and dark where the patch is bright. More echo than note, half of it
        // room, and a little crushed: the phrase is short and what follows it is long
        DemoJam.tune(lead, DelaySync.EIGHTH, params -> params
                        .withWaveform(Waveform.SQUARE).withVoices(5).withDetune(26.88f).withRelease(0.3f)
                        .withCutoff(170.1f).withResonance(0.382f).withFilterEnvAmount(1444f)
                        .withDrive(0.978f),
                effects -> effects
                        .withDelayMix(0.691f).withDelayFeedback(0.469f)
                        .withReverbSize(0.6f).withReverbMix(0.559f).withCrush(0.184f));
        Instrument keys = Instrument.of(KEYS_SYNTH);
        keys.setMidi(0, 74, 64);
        // five saws, hardly driven, through a filter that rings: each stab is a short bright
        // ping. A slap of an echo under a tenth of a second, a small room, and ducked deep under
        // the kick
        DemoJam.tune(keys, DelaySync.FREE, params -> params
                        .withVoices(5).withDetune(15.33f).withSustain(0.639f).withRelease(0.09f)
                        .withCutoff(2563f).withResonance(0.7125f).withFilterEnvAmount(798.4f)
                        .withDrive(0.054f),
                effects -> effects
                        .withDelayMillis(92.2f).withDelayMix(0.206f).withDelayFeedback(0.313f)
                        .withReverbSize(0.494f).withReverbMix(0.217f)
                        .withDuck(0.611f, 250).withCrush(0.1f));
        Instrument bass = Instrument.of(BASS_SYNTH);
        bass.setMidi(1, 74, 64);
        // four detuned squares whose filter snaps wide open on every note: a bass with a bite at
        // the front, heard on small speakers too. It plays with the kick here, so it does not
        // duck under it
        DemoJam.tune(bass, DelaySync.FREE, params -> params
                        .withWaveform(Waveform.SQUARE).withVoices(4).withDetune(14.72f).withSustain(0.8f)
                        .withCutoff(2697f).withResonance(0.2836f).withFilterEnvAmount(5368f)
                        .withDrive(0.389f),
                effects -> effects.withDelayMix(0.261f).withCrush(0.083f));

        // the faders as they were left: the bass in front, the lead level with the drums, the
        // keys behind both
        TrackList tracks = TrackList.drumsOnly();
        tracks.add(new StudioTrack.Melody("Lead", 1.04f, false, new MelodySource.OwnNotes(lead(), null), lead));
        tracks.add(new StudioTrack.Melody("Keys", 0.67f, false, new MelodySource.OwnNotes(keys(), null), keys));
        tracks.add(new StudioTrack.Melody("Bass", 1.37f, false, new MelodySource.OwnNotes(bass(), null), bass));
        tracks.select(0);
        session.startWith(tracks, Sounds.resolveSynth(LEAD_SYNTH), Sounds.drumPatterns().get(DRUMS), BPM, BARS);
        session.setChords("Cm Cm Fm G7");
    }

    static List<Note> keys() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            for (int eighth = 0; eighth < 8; eighth++) {
                // the off-beats are the loud ones, so the stabs answer the kick and the snare
                // instead of doubling them
                float velocity = eighth % 2 == 1 ? 0.8f : 0.5f;
                for (int pitch : STABS[bar % STABS.length]) {
                    notes.add(new Note(bar * Session.BEATS_PER_BAR + eighth * 0.5, new Voice.Pitch(pitch),
                            STAB, velocity));
                }
            }
        }
        return notes;
    }

    static List<Note> bass() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            int root = ROOTS[bar % ROOTS.length];
            int next = ROOTS[(bar + 1) % ROOTS.length];
            notes.add(new Note(at(bar, BASS_STEPS[0]), new Voice.Pitch(root), 1.25, 0.9f));
            notes.add(new Note(at(bar, BASS_STEPS[1]), new Voice.Pitch(root), 0.4, 0.7f));
            notes.add(new Note(at(bar, BASS_STEPS[2]), new Voice.Pitch(root), 1.25, 0.85f));
            // where the chord stays the bass jumps an octave, and where it changes it steps to
            // the new root from a semitone away, on the side it is coming from
            int turn = next == root ? root + 12 : next > root ? next - 1 : next + 1;
            notes.add(new Note(at(bar, TURN_STEP), new Voice.Pitch(turn), 0.4, 0.75f));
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
                        line[i][2] * 0.25 - 0.05, i == 0 ? 0.75f : 0.62f));
            }
        }
        return notes;
    }

    /** Where sixteenth {@code step} of {@code bar} falls. */
    private static double at(int bar, int step) {
        return bar * Session.BEATS_PER_BAR + step * 0.25;
    }
}
