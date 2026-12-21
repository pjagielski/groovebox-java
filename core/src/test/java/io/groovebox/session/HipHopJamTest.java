package io.groovebox.session;

import io.groovebox.model.MelodyTrack;
import io.groovebox.model.Note;
import io.groovebox.model.Song;
import io.groovebox.model.Voice;
import io.groovebox.synth.DelaySync;
import io.groovebox.synth.Waveform;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HipHopJamTest {

    private static Session demo() {
        Session session = new Session();
        HipHopJam.startIn(session);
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

    @Test
    void theDemoIsADrumKitALeadTheKeysAndABassWithNothingToUndo() {
        Session session = demo();

        assertEquals(List.of("Drums", "Lead", "Keys", "Bass"),
                session.tracks().tracks().stream().map(StudioTrack::name).toList());
        assertEquals(Sounds.drumPatterns().get("hip-hop").size(), session.rows().size());
        assertEquals(92, session.bpm());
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
        assertEquals(HipHopJam.lead().size(), ((MelodyTrack) heard.tracks().get(lead)).notes().size());
        assertEquals(HipHopJam.keys().size(), ((MelodyTrack) heard.tracks().get(lead + 1)).notes().size());
        assertEquals(HipHopJam.bass().size(), ((MelodyTrack) heard.tracks().get(lead + 2)).notes().size());
    }

    @Test
    void theSoundsAreTheOnesTurnedOnTheBox() {
        Session session = demo();
        var lead = ((StudioTrack.Melody) session.tracks().get(1)).instrument().setting();
        var keys = ((StudioTrack.Melody) session.tracks().get(2)).instrument().setting();
        var bass = ((StudioTrack.Melody) session.tracks().get(3)).instrument().setting();

        assertEquals(Waveform.SQUARE, lead.params().waveform());
        assertEquals(5, lead.params().unisonVoices());
        assertTrue(lead.params().cutoffHz() < 200, "dark");
        assertEquals(DelaySync.EIGHTH.name(), lead.delaySync());
        assertEquals(60_000 / 92.0 / 2, lead.effects().delayMillis(), 1e-2, "an eighth at 92");
        assertTrue(lead.effects().delayMix() > 0.5f, "more echo than note");
        assertTrue(lead.effects().reverbMix() > 0.5f, "half of it the room");
        assertTrue(keys.effects().duckDepth() > 0.5f, "the keys duck deep under the kick");
        assertTrue(keys.effects().delayMillis() < 100, "a slap, not an echo");
        assertTrue(keys.params().resonance() > 0.7f, "the filter rings");
        assertEquals(0, bass.effects().duckDepth(), "the bass plays with the kick, so it does not duck");
        assertEquals(Waveform.SQUARE, bass.params().waveform());
        assertTrue(bass.params().filterEnvAmountHz() > 5000, "the bite at the front");
        assertTrue(((StudioTrack.Melody) session.tracks().get(3)).gain() > ((StudioTrack.Melody) session.tracks().get(2)).gain(),
                "the bass in front of the keys");
    }

    @Test
    void theLeadPlaysNotesOfTheChordOneAtATime() {
        List<Note> lead = HipHopJam.lead();

        for (int bar = 0; bar < HipHopJam.BARS; bar++) {
            List<Integer> chord = Arrays.stream(HipHopJam.CHORDS[bar % HipHopJam.CHORDS.length])
                    .map(note -> note % 12).boxed().toList();
            for (Note note : inBar(lead, bar)) {
                assertTrue(chord.contains(pitch(note) % 12), "bar " + (bar + 1) + ": " + pitch(note));
            }
        }
        for (int i = 1; i < lead.size(); i++) {
            assertTrue(lead.get(i).beat() > lead.get(i - 1).beat() + lead.get(i - 1).durationBeats(),
                    "one note at a time");
        }
    }

    @Test
    void theLeadRestsForMostOfTheLoop() {
        List<Note> lead = HipHopJam.lead();

        double sounding = lead.stream().mapToDouble(Note::durationBeats).sum();
        assertTrue(sounding < HipHopJam.BARS * Session.BEATS_PER_BAR / 3.0, "under a third of the loop: " + sounding);
        assertTrue(inBar(lead, 1).isEmpty(), "the bar after the first phrase is the echo's");
        assertTrue(inBar(lead, 5).isEmpty(), "and so is the one after the fifth");
        for (int bar = 0; bar < HipHopJam.BARS; bar++) {
            assertTrue(inBar(lead, bar).size() <= 3, "bar " + (bar + 1));
        }
    }

    @Test
    void aPhraseIsThreeNotesOnTheKicksSteps() {
        String kick = Sounds.drumPatterns().get("hip-hop").getFirst().steps();

        for (int bar : new int[] {0, 2, 4, 6, 7}) {
            assertEquals(3, HipHopJam.LINE[bar].length, "bar " + (bar + 1));
            for (int[] note : HipHopJam.LINE[bar]) {
                assertNotEquals('.', kick.charAt(note[0]), "bar " + (bar + 1) + ", step " + note[0]);
            }
        }
    }

    @Test
    void theSecondTimeRoundAnswersRatherThanRepeats() {
        for (int bar = 0; bar < HipHopJam.CHORDS.length; bar++) {
            int[][] first = HipHopJam.LINE[bar];
            int[][] second = HipHopJam.LINE[bar + HipHopJam.CHORDS.length];
            if (first.length > 0 || second.length > 0) {
                assertNotEquals(Arrays.deepToString(first), Arrays.deepToString(second), "bar " + (bar + 5));
            }
        }
    }

    @Test
    void theKeysStabEveryEighthAndLeanOnTheOffBeats() {
        List<Note> keys = HipHopJam.keys();
        int voices = HipHopJam.STABS[0].length;

        assertEquals(HipHopJam.BARS * 8 * voices, keys.size());
        for (int stab = 0; stab < keys.size(); stab += voices) {
            Note first = keys.get(stab);
            assertEquals(stab / voices * 0.5, first.beat(), 1e-9, "on the eighth");
            assertTrue(first.durationBeats() < 0.25, "short");
            boolean offBeat = stab / voices % 2 == 1;
            assertEquals(offBeat, first.velocity() > 0.6f, "the off-beats are the loud ones");
            for (int voice = 1; voice < voices; voice++) {
                assertEquals(first.beat(), keys.get(stab + voice).beat(), "struck together");
            }
        }
    }

    @Test
    void theStabsPlayTheBarsChord() {
        List<Note> keys = HipHopJam.keys();

        for (int bar = 0; bar < HipHopJam.BARS; bar++) {
            List<Integer> chord = Arrays.stream(HipHopJam.CHORDS[bar % HipHopJam.CHORDS.length])
                    .map(note -> note % 12).boxed().toList();
            for (Note note : inBar(keys, bar)) {
                assertTrue(chord.contains(pitch(note) % 12), "bar " + (bar + 1) + ": " + pitch(note));
            }
        }
    }

    @Test
    void theBassPlaysWithTheKickAndTurnsAtTheEndOfTheBar() {
        List<Note> bass = HipHopJam.bass();
        String kick = Sounds.drumPatterns().get("hip-hop").getFirst().steps();

        for (int bar = 0; bar < HipHopJam.BARS; bar++) {
            List<Note> notes = inBar(bass, bar);
            double from = bar * Session.BEATS_PER_BAR;
            int root = pitch(notes.getFirst());
            assertEquals(HipHopJam.CHORDS[bar % HipHopJam.CHORDS.length][0] % 12, root % 12, "bar " + (bar + 1));
            for (Note note : notes.subList(0, notes.size() - 1)) {
                assertNotEquals('.', kick.charAt((int) Math.round((note.beat() - from) * 4)), "with a kick");
                assertEquals(root, pitch(note));
            }
            int next = pitch(inBar(bass, (bar + 1) % HipHopJam.BARS).getFirst());
            int turn = pitch(notes.getLast());
            if (next == root) {
                assertEquals(root + 12, turn, "bar " + (bar + 1) + " jumps an octave");
            } else {
                assertEquals(1, Math.abs(next - turn), "bar " + (bar + 1) + " steps into the next root");
            }
        }
    }
}
