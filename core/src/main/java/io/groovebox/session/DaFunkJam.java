package io.groovebox.session;

import io.groovebox.model.Drum;
import io.groovebox.model.DrumTrack;
import io.groovebox.model.Envelope;
import io.groovebox.model.Note;
import io.groovebox.model.Scale;
import io.groovebox.model.Voice;
import io.groovebox.synth.DelaySync;
import io.groovebox.synth.FilterKind;

import java.util.ArrayList;
import java.util.List;

/**
 * Four bars from the <a href="https://livecoding-recipes.github.io/remake/2016/04/03/recreating-da-funk.html">
 * Live-coding Recipes reconstruction of Da Funk</a>, played entirely by the box.
 *
 * <p>Under the wah lead runs the acid line, as it is programmed on a Behringer TD-3 in
 * <a href="https://www.youtube.com/shorts/Synq17YIdwk">How to create "Da Funk" pattern</a>: one bar
 * of sixteen steps, with its accents and slides, four times round.
 *
 * <p>It is not offered under Load demo. The README film and the tests still play it.
 */
public final class DaFunkJam {
    static final int BARS = 4;

    private DaFunkJam() {}

    public static void startIn(Session session) {
        var lead = Instrument.of("funk");
        DemoJam.tune(lead, DelaySync.FREE,
                p -> p.withCutoff(100).withFilterEnvAmount(2330).withSustain(.82f).withRelease(1.442f),
                e -> e.withDelayFeedback(.57f).withDuck(.38f, e.duckMillis()));
        var tracks = TrackList.startingWith("Wah", new MelodySource.OwnNotes(theme(), null), lead);
        var acid = Instrument.of("acid");
        // first matched to the TD-3 in the video by measuring both, then turned on the box by ear.
        // No sub, since a 303 has no sine under it, and the four-pole ladder. The ear opened the
        // filter far wider than the measurement had it and spread five saws, which a 303 does not
        // have, but the box sounds better for it under the wah. The drive is all the way up and
        // the crusher just on, a little room, and the level holds while the filter shuts, as a
        // 303's does
        DemoJam.tune(acid, DelaySync.FREE,
                p -> p.withVoices(5).withDetune(14.5f).withSub(0).withFilter(FilterKind.LADDER)
                        .withCutoff(5050).withResonance(.36f).withFilterEnvAmount(4000)
                        .withFilterEnvelope(p.filterAttackSeconds(), .15f, p.filterSustainLevel(),
                                p.filterReleaseSeconds())
                        .withSustain(.55f).withRelease(.08f).withDrive(2),
                e -> e.withCrush(.18f).withReverbMix(.1f));
        // the 303 carries the riff, so it sits a little over the wah, which is half way down:
        // measured alone, the 303 at full gain is some ten decibels under the wah at full gain
        tracks.replace(1, tracks.get(1).withGain(.5f));
        tracks.add(new StudioTrack.Melody("303", 1.6f, false, new MelodySource.OwnNotes(acidLine(), null), acid));
        tracks.select(1);
        var beat = List.of(
                new DrumTrack(Drum.KICK, "X...X...X...X...", .66f),
                new DrumTrack(Drum.FAT_KICK, "X...X...X...X...", .36f),
                new DrumTrack(Drum.SNARE, "....X.......X...", .68f),
                new DrumTrack(Drum.CLOSED_HAT, "..x...x...x...xx", .43f));
        session.startWith(tracks, lead.synth(), beat, 110, BARS);
        session.setScale(new Scale(7, Scale.Mode.MINOR));
        session.setChords("");
    }

    private static List<Note> theme() {
        var notes = new ArrayList<Note>();
        double beat = 0;
        for (int[] note : PHRASE) {
            double duration = note[1] * .5;
            notes.add(new Note(beat, new Voice.Pitch(note[0]), duration, 1));
            beat += duration;
        }
        return List.copyOf(notes);
    }

    /**
     * The 303 line, a bar of sixteen steps written as a TD-3 takes them: a note, an octave down
     * ({@code D}) or up ({@code U}) from the one the keys sit in, and an accent ({@code A}) and a
     * slide ({@code S}). Every step plays. A step's gate is open for half of it, and a slide
     * keeps it open for the whole step and on into the next, which is then glided to instead of
     * struck. The last step slides back into the first, from bar to bar.
     */
    static final String[] STEPS = {
            "G D", "A# U", "G S", "F U", "D# AS", "C A", "C D AS", "C U A",
            "D# U S", "D# D", "F U S", "G U AS", "A# D", "G D S", "C D S", "G S"
    };
    /**
     * The octave the keys sit in without {@code D} or {@code U}: from the C two octaves below
     * middle C. Heard in the video, the first step is the G at 49 Hz and the second the B flat at
     * 233, so the line goes down to the C at 33 Hz, which is as low as a 303 goes.
     */
    static final int KEYS_C = 36;
    static final float ACCENTED = 1f, PLAIN = .7f;

    static List<Note> acidLine() {
        var names = List.of("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B");
        var notes = new ArrayList<Note>();
        for (int bar = 0; bar < BARS; bar++) {
            for (int step = 0; step < STEPS.length; step++) {
                // the note's name first, then what is done to it
                var fields = List.of(STEPS[step].split(" "));
                var marks = String.join("", fields.subList(1, fields.size()));
                int pitch = KEYS_C + names.indexOf(fields.getFirst())
                        + (marks.contains("D") ? -12 : marks.contains("U") ? 12 : 0);
                boolean slide = marks.contains("S");
                double beat = bar * Session.BEATS_PER_BAR + step * .25;
                notes.add(new Note(beat, new Voice.Pitch(pitch), slide ? .25 : .125,
                        marks.contains("A") ? ACCENTED : PLAIN, Envelope.NONE, slide));
            }
        }
        return List.copyOf(notes);
    }

    // Pitch and length in eighths. The longer notes anticipate the next bar.
    private static final int[][] PHRASE = {
            {67, 4}, {65, 1}, {67, 1}, {70, 1},
            {62, 5}, {60, 1}, {62, 1}, {65, 1},
            {58, 5}, {57, 1}, {58, 1}, {62, 1},
            {55, 5}, {57, 2}, {58, 2}
    };
}
