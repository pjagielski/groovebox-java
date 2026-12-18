package io.groovebox.session;

import io.groovebox.model.MelodyTrack;
import io.groovebox.model.Note;
import io.groovebox.model.Song;
import io.groovebox.model.Voice;
import io.groovebox.synth.DelaySync;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DancehallJamTest {

    private static Session demo() {
        Session session = new Session();
        DancehallJam.startIn(session);
        return session;
    }

    private static int pitch(Note note) {
        return ((Voice.Pitch) note.voice()).midiNote();
    }

    private static List<Note> inBar(List<Note> notes, int bar) {
        double from = bar * Session.BEATS_PER_BAR;
        return notes.stream()
                .filter(note -> note.beat() >= from && note.beat() < from + Session.BEATS_PER_BAR).toList();
    }

    private static List<Integer> chord(int bar) {
        return Arrays.stream(DancehallJam.CHORDS[bar % DancehallJam.CHORDS.length])
                .map(note -> note % 12).boxed().toList();
    }

    private static String kick() {
        return Sounds.drumPatterns().get("dancehall").getFirst().steps();
    }

    @Test
    void theDemoIsADrumKitALeadTheKeysAndABassWithNothingToUndo() {
        Session session = demo();

        assertEquals(List.of("Drums", "Lead", "Keys", "Bass"),
                session.tracks().tracks().stream().map(StudioTrack::name).toList());
        assertEquals(Sounds.drumPatterns().get("dancehall").size(), session.rows().size());
        assertEquals(100, session.bpm());
        assertEquals(8, session.bars());
        assertEquals(4, session.progression().bars().size(), "every chord is one the field can name");
        assertNull(session.config(), "made in code, not read");
        assertFalse(session.undo());
    }

    @Test
    void theEngineIsHandedEveryNoteOverTheWholeLoop() {
        Session session = demo();

        Song heard = session.jam().song();
        int lead = session.rows().size();
        assertEquals(32, ((MelodyTrack) heard.tracks().get(lead)).patternLengthBeats());
        assertEquals(DancehallJam.lead().size(), ((MelodyTrack) heard.tracks().get(lead)).notes().size());
        assertEquals(DancehallJam.keys().size(), ((MelodyTrack) heard.tracks().get(lead + 1)).notes().size());
        assertEquals(DancehallJam.bass().size(), ((MelodyTrack) heard.tracks().get(lead + 2)).notes().size());
    }

    @Test
    void theKickTheBassFollowsCountsThreeThreeTwo() {
        String kick = kick();

        for (int step = 0; step < kick.length(); step++) {
            boolean played = Arrays.stream(DancehallJam.KICK_STEPS).anyMatch(Integer.valueOf(step)::equals);
            assertEquals(played, kick.charAt(step) != '.', "step " + step);
        }
    }

    @Test
    void theLeadsEchoComesBackEveryThreeSixteenths() {
        var lead = ((StudioTrack.Melody) demo().tracks().get(1)).instrument().setting();

        assertEquals(DelaySync.DOTTED_EIGHTH.name(), lead.delaySync());
        assertEquals(60_000 / 100.0 * 0.75, lead.effects().delayMillis(), 1e-2, "three sixteenths at 100");
        assertTrue(lead.effects().delayMix() > 0);
    }

    @Test
    void theKeysDuckUnderTheKickAndTheBassDoesNot() {
        Session session = demo();

        assertTrue(((StudioTrack.Melody) session.tracks().get(2)).instrument().setting().effects().duckDepth() > 0);
        assertEquals(0, ((StudioTrack.Melody) session.tracks().get(3)).instrument().setting().effects().duckDepth());
    }

    @Test
    void theBassPlaysOnEveryKickAndStartsEachBarOnItsRoot() {
        List<Note> bass = DancehallJam.bass();

        assertEquals(DancehallJam.BARS * DancehallJam.KICK_STEPS.length, bass.size());
        for (int bar = 0; bar < DancehallJam.BARS; bar++) {
            List<Note> notes = inBar(bass, bar);
            double from = bar * Session.BEATS_PER_BAR;
            for (int i = 0; i < notes.size(); i++) {
                assertEquals(DancehallJam.KICK_STEPS[i] * 0.25, notes.get(i).beat() - from, 1e-9);
                assertTrue(pitch(notes.get(i)) <= 40, "no higher than E2");
            }
            assertEquals(chord(bar).getFirst(), pitch(notes.get(0)) % 12, "bar " + (bar + 1));
            assertEquals(pitch(notes.get(0)), pitch(notes.get(1)));
            assertTrue(chord(bar).contains(pitch(notes.get(2)) % 12), "bar " + (bar + 1));
            assertTrue(notes.get(3).beat() + notes.get(3).durationBeats() < from + Session.BEATS_PER_BAR);
        }
    }

    @Test
    void theBassStepsIntoTheOtherChordAndFallsAFifthIntoItsOwn() {
        List<Note> bass = DancehallJam.bass();

        for (int bar = 0; bar < DancehallJam.BARS; bar++) {
            int root = pitch(inBar(bass, bar).getFirst());
            int last = pitch(inBar(bass, bar).getLast());
            int next = pitch(inBar(bass, (bar + 1) % DancehallJam.BARS).getFirst());
            if (next != root) {
                assertTrue(Math.abs(next - last) <= 2, "bar " + (bar + 1) + " steps into the next root");
            } else {
                assertNotEquals(root, last, "bar " + (bar + 1) + " moves before it comes back");
            }
        }
    }

    @Test
    void theKeysStabTheOffBeatsAndLeanOnTheSnares() {
        List<Note> keys = DancehallJam.keys();
        int voices = DancehallJam.STABS[0].length;
        String kick = kick();

        assertEquals(DancehallJam.BARS * 4 * voices, keys.size());
        for (int stab = 0; stab < keys.size(); stab += voices) {
            Note first = keys.get(stab);
            assertEquals(0.5, first.beat() % 1, 1e-9, "on the off-beat");
            assertEquals('.', kick.charAt((int) Math.round(first.beat() % 4 * 4)), "where the kick is not");
            assertTrue(first.durationBeats() < 0.25, "short");
            boolean snare = stab / voices % 2 == 1;
            assertEquals(snare, first.velocity() > 0.7f, "the snare's off-beats are the loud ones");
        }
    }

    @Test
    void theStabsPlayTheBarsChordAndOneNoteMovesBetweenTheTwo() {
        List<Note> keys = DancehallJam.keys();

        for (int bar = 0; bar < DancehallJam.BARS; bar++) {
            for (Note note : inBar(keys, bar)) {
                assertTrue(chord(bar).contains(pitch(note) % 12), "bar " + (bar + 1) + ": " + pitch(note));
            }
        }
        int moved = 0;
        for (int voice = 0; voice < DancehallJam.STABS[0].length; voice++) {
            moved += DancehallJam.STABS[1][voice] == DancehallJam.STABS[2][voice] ? 0 : 1;
        }
        assertEquals(1, moved);
    }

    @Test
    void theLeadPlaysNotesOfTheChordOneAtATime() {
        List<Note> lead = DancehallJam.lead();

        for (int bar = 0; bar < DancehallJam.BARS; bar++) {
            for (Note note : inBar(lead, bar)) {
                assertTrue(chord(bar).contains(pitch(note) % 12), "bar " + (bar + 1) + ": " + pitch(note));
            }
        }
        for (int i = 1; i < lead.size(); i++) {
            assertTrue(lead.get(i).beat() > lead.get(i - 1).beat() + lead.get(i - 1).durationBeats(),
                    "one note at a time");
        }
    }

    @Test
    void theLeadRestsForMostOfTheLoop() {
        List<Note> lead = DancehallJam.lead();

        double sounding = lead.stream().mapToDouble(Note::durationBeats).sum();
        assertTrue(sounding < DancehallJam.BARS * Session.BEATS_PER_BAR / 3.0, "under a third of the loop: " + sounding);
        assertTrue(inBar(lead, 1).isEmpty(), "the bar after the first phrase is the echo's");
        assertTrue(inBar(lead, 5).isEmpty(), "and so is the one after the fifth");
    }

    @Test
    void aPhraseStartsOnTwoKicksAndEndsOnTheSnare() {
        for (int bar : new int[] {0, 2, 4, 6}) {
            int[][] phrase = DancehallJam.LINE[bar];
            assertEquals(List.of(0, 3, 6), Arrays.stream(phrase).map(note -> note[0]).toList(), "bar " + (bar + 1));
        }
    }

    @Test
    void theSecondTimeRoundAnswersRatherThanRepeats() {
        for (int bar = 0; bar < DancehallJam.CHORDS.length; bar++) {
            int[][] first = DancehallJam.LINE[bar];
            int[][] second = DancehallJam.LINE[bar + DancehallJam.CHORDS.length];
            if (first.length > 0 || second.length > 0) {
                assertNotEquals(Arrays.deepToString(first), Arrays.deepToString(second), "bar " + (bar + 5));
            }
        }
    }
}
