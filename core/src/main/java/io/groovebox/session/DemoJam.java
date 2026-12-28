package io.groovebox.session;

import io.groovebox.model.Note;
import io.groovebox.model.Voice;
import io.groovebox.synth.DelaySync;
import io.groovebox.synth.EffectParams;
import io.groovebox.synth.SynthParams;
import io.groovebox.synth.SynthSetting;
import io.groovebox.synth.Waveform;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The optional demo loaded from the box's title bar: Am9 Fmaj9 Dm9 E7♭9, a bar each and
 * twice round, under a plucked lead echoing on the dotted eighth, a pad holding the chords and
 * pumping under the kick, a sub bass on the off-beats, and the disco pattern. Written here as
 * notes, so the box sounds at once without a file of any kind - and played rather than typed: the
 * hands are uneven and the off-beat sixteenths a little late.
 *
 * <p>Two plucks ask a question in one bar, and a single held note answers late in the next.
 * The echo and a quiet pedal carry the rhythm in between. The last bar drops the pedal and runs
 * up the E7♭9 to bring the loop back to its start. The line is written high and played
 * {@link #LOWERED} notes of its chord lower so it sits in the middle of the keyboard.
 *
 * <p>The ninths are what keep it from the four chords everybody knows: the chords share so many
 * notes that the pad hardly moves while the bass walks under it, and the E's flat ninth is the F
 * the Dm9 had, its third the G sharp that pulls back to A when the loop comes round.
 */
public final class DemoJam {
    public static final String LEAD_SYNTH = "pluck";
    static final String PAD_SYNTH = "pad";
    static final String BASS_SYNTH = "sub";
    static final String DRUMS = "disco";
    static final double BPM = 120;
    static final int BARS = 8;
    static final int SIXTEENTHS = 16;

    // Each chord gives the lead five notes to move through, from the root up.
    static final int[][] CHORDS = {
            {69, 72, 76, 79, 83}, // Am9: A C E G B
            {65, 69, 72, 76, 79}, // Fmaj9: F A C E G
            {62, 65, 69, 72, 76}, // Dm9: D F A C E
            {64, 68, 71, 74, 77}, // E7♭9: E G♯ B D F
    };
    // the same chords for the pad, voiced so that no voice moves more than a whole tone to the next,
    // round the loop too: two notes change from Am9 to Fmaj9, two to Dm9, two to E7♭9 and three
    // back to Am9
    private static final int[][] PAD_CHORDS = {
            {52, 55, 57, 59}, // E G A B
            {52, 55, 57, 60}, // E G A C
            {50, 53, 57, 60}, // D F A C
            {50, 53, 56, 59}, // D F G♯ B
    };
    // each bar's root, for the bass: as low as a sub bass still carries, A1 F1 D2 E1
    private static final int[] ROOTS = {33, 29, 38, 28};
    // the last bass note before the chords come round: G sharp, the E chord's third and a semitone under A
    private static final int LEADING_NOTE = 32;

    private static final int[] QUESTION_STEPS = {0, 6};
    private static final int[] ANSWER_STEPS = {14};
    private static final int[] ENDING_STEPS = {0, 3, 6, 8, 11, 14};
    // The quiet root notes keep the original pulse under the sparser upper line.
    private static final int[] PEDAL_STEPS = {1, 2, 4, 5, 7, 9, 10, 12, 13};
    // Each pair gives the question and answer their pitches over the changing chords.
    static final int[][] LINE = {
            {76, 83},         // Am9    E B
            {72},             // Fmaj9  C
            {77, 72},         // Dm9    F C
            {77},             // E7♭9   F
            {83, 79},         // Am9    B G
            {79},             // Fmaj9  G
            {81, 76},         // Dm9    A E
            {71, 74, 77, 80, 83, 86}, // E7♭9   B D F G♯ B D
    };
    /**
     * How many notes of its chord the line is played below where it is written: five would be an
     * octave, three is a few inversions, about a fifth or a sixth down.
     */
    static final int LOWERED = 3;
    // how much later than the grid an off-beat sixteenth lands, in beats: about 10 ms here
    static final double SWING = 0.02;
    static final double SUNG = 0.22;
    private static final double TICK = 0.08;

    private DemoJam() {
    }

    /** Starts {@code session} on the demo: the drums, the lead, the pad and the bass, nothing to undo. */
    public static void startIn(Session session) {
        // the patches as they were turned on the box by ear, not as they come
        Instrument lead = Instrument.of(LEAD_SYNTH);
        lead.setMidi(0, 74, 64);
        // three squares rather than seven saws, a resonant filter opened less far by each pick: a
        // hollower, more vocal pluck, with a dotted-eighth echo that trails into the rests
        tune(lead, DelaySync.DOTTED_EIGHTH, params -> params
                        .withWaveform(Waveform.SQUARE).withVoices(3).withDetune(21.2f)
                        .withCutoff(829.8f).withResonance(0.70f).withFilterEnvAmount(3877f),
                effects -> effects
                        .withDelayMix(0.46f).withDelayFeedback(0.44f)
                        .withReverbSize(0.7f).withReverbMix(0.22f));
        Instrument pad = Instrument.of(PAD_SYNTH);
        pad.setMidi(1, 74, 64);
        // darker and a little wider than the patch, and ducked deep under each kick, swelling back
        // before the next: the pad breathes with the beat
        tune(pad, DelaySync.FREE, params -> params
                        .withDetune(24.35f).withRelease(0.733f)
                        .withCutoff(1506f).withResonance(0.50f),
                effects -> effects
                        .withReverbSize(0.8f).withReverbMix(0.35f)
                        .withDuck(0.81f, 420));
        Instrument bass = Instrument.of(BASS_SYNTH);
        bass.setMidi(2, 74, 64);
        // five detuned squares through an open, driven filter, a little crushed: a bass that is
        // heard on small speakers too, not only felt, and ducked a little under the kick
        tune(bass, DelaySync.FREE, params -> params
                        .withWaveform(Waveform.SQUARE).withVoices(5).withDetune(18.06f)
                        .withCutoff(4338f).withDrive(0.413f),
                effects -> effects
                        .withDuck(0.32f, 250).withCrush(0.19f));

        TrackList tracks = TrackList.startingWith("Lead", new MelodySource.OwnNotes(lead(), null), lead);
        tracks.add(new StudioTrack.Melody("Pad", 0.45f, false, new MelodySource.OwnNotes(pad(), null), pad));
        tracks.add(new StudioTrack.Melody("Bass", 0.9f, false, new MelodySource.OwnNotes(bass(), null), bass));
        tracks.select(0);
        session.startWith(tracks, Sounds.resolveSynth(LEAD_SYNTH), Sounds.drumPatterns().get(DRUMS), BPM, BARS);
        // what the chord field can name of them: it knows sevenths, not ninths
        session.setChords("Am7 Fmaj7 Dm7 E7");
    }

    /** Turns the knobs of {@code instrument} away from its patch; the other demos set their sounds the same way. */
    static void tune(Instrument instrument, DelaySync sync, UnaryOperator<SynthParams> sound,
                             UnaryOperator<EffectParams> effects) {
        SynthSetting setting = instrument.setting();
        instrument.set(new SynthSetting(setting.preset(), sound.apply(setting.params()),
                effects.apply(setting.effects()), sync.name()));
    }

    /** The lead: the plucked line and its quiet pedal, eight bars of it. Public so the studio can check its disco example against it. */
    public static List<Note> lead() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            double barStart = bar * Session.BEATS_PER_BAR;
            boolean ending = bar == BARS - 1;
            int[] steps = ending ? ENDING_STEPS : bar % 2 == 0 ? QUESTION_STEPS : ANSWER_STEPS;
            int[] chord = CHORDS[bar % CHORDS.length];
            for (int accent = 0; accent < steps.length; accent++) {
                int step = steps[accent];
                // The downbeat starts the question, and the late answer rings into the next bar.
                float velocity = switch (step) {
                    case 0 -> 0.95f;
                    case 3 -> 0.79f;
                    default -> 0.82f;
                };
                double length = step == 14 ? 2 * SUNG : SUNG;
                int pitch = lower(LINE[bar][accent], chord, LOWERED);
                notes.add(new Note(at(barStart, step), new Voice.Pitch(pitch), length, velocity));
            }
            if (!ending) {
                var root = new Voice.Pitch(chord[0] - 12);
                for (int i = 0; i < PEDAL_STEPS.length; i++) {
                    notes.add(new Note(at(barStart, PEDAL_STEPS[i]), root, TICK, i % 2 == 0 ? 0.5f : 0.4f));
                }
            }
        }
        notes.sort(Comparator.comparingDouble(Note::beat));
        return notes;
    }

    /** {@code pitch} moved {@code steps} notes of {@code chord} down: an inversion lower for every step. */
    static int lower(int pitch, int[] chord, int steps) {
        int lowered = pitch;
        for (int step = 0; step < steps; step++) {
            do {
                lowered--;
            } while (!inChord(lowered, chord));
        }
        return lowered;
    }

    private static boolean inChord(int pitch, int[] chord) {
        for (int note : chord) {
            if (Math.floorMod(note - pitch, 12) == 0) {
                return true;
            }
        }
        return false;
    }

    /** Where sixteenth {@code step} of a bar falls, the off-beat ones a little late. */
    private static double at(double barStart, int step) {
        return barStart + step * 0.25 + (step % 2 == 1 ? SWING : 0);
    }

    /** The pad: each bar's chord, held. Public so the studio can check its disco example against it. */
    public static List<Note> pad() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            for (int pitch : PAD_CHORDS[bar % PAD_CHORDS.length]) {
                // held to just before the next chord, so the two do not smear into one
                notes.add(new Note(bar * Session.BEATS_PER_BAR, new Voice.Pitch(pitch),
                        Session.BEATS_PER_BAR - 0.1, 0.5f));
            }
        }
        return notes;
    }

    /** The bass: each bar's root on the off-beats. Public so the studio can check its disco example against it. */
    public static List<Note> bass() {
        List<Note> notes = new ArrayList<>();
        for (int bar = 0; bar < BARS; bar++) {
            for (int beat = 0; beat < Session.BEATS_PER_BAR; beat++) {
                boolean last = bar % ROOTS.length == ROOTS.length - 1 && beat == Session.BEATS_PER_BAR - 1;
                // between the kicks rather than on them, so the two do not fight for the low end,
                // and held up to the next kick
                notes.add(new Note(bar * Session.BEATS_PER_BAR + beat + 0.5,
                        new Voice.Pitch(last ? LEADING_NOTE : ROOTS[bar % ROOTS.length]), 0.48, beat == 0 ? 0.9f : 0.8f));
            }
        }
        return notes;
    }
}
