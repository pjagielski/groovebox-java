package io.groovebox.session;

import io.groovebox.model.Drum;
import io.groovebox.model.MelodyTrack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class EmptySessionTest {
    @Test
    void removingOneOfTwoHatRowsKeepsTheOtherAndCanBeUndone() {
        Session session = new Session();
        DemoJam.startIn(session);
        var original = session.rows();
        assertEquals(Drum.CLOSED_HAT, original.get(1).drum());
        assertEquals(Drum.CLOSED_HAT, original.get(2).drum());
        var before = session.jam().song().tracks();

        assertTrue(session.removeDrumRow(2));
        assertEquals(original.subList(0, 2), session.rows());
        var heard = session.jam().song().tracks();
        assertEquals(before.subList(0, 2), heard.subList(0, 2));
        assertEquals(before.subList(3, before.size()), heard.subList(2, heard.size()));
        assertTrue(session.undo());
        assertEquals(original, session.rows());
        assertTrue(session.redo());
        assertEquals(original.subList(0, 2), session.rows());
    }

    @Test
    void theLastDrumRowStaysEditable() {
        Session session = new Session();
        session.startEmpty();
        while (session.rows().size() > 1) {
            assertTrue(session.removeDrumRow(session.rows().size() - 1));
        }
        assertFalse(session.removeDrumRow(0));
        session.cycleAccent(0, 0);
        assertEquals(0.8f, session.rows().getFirst().accents()[0]);
    }

    @Test
    void anAddedDrumCanBeSequencedSavedAndUndone(@TempDir Path directory) throws Exception {
        Session session = new Session();
        DemoJam.startIn(session);
        var original = session.rows();

        int clap = session.addDrumRow(Drum.CLAP);
        int openHat = session.addDrumRow(Drum.OPEN_HAT);
        assertEquals(original, session.rows().subList(0, clap));
        assertEquals(Drum.CLAP, session.rows().get(clap).drum());
        assertEquals(Drum.OPEN_HAT, session.rows().get(openHat).drum());
        var clapTrack = (MelodyTrack) session.jam().song().tracks().get(clap);
        assertTrue(clapTrack.notes().isEmpty());

        session.cycleAccent(clap, 4);
        clapTrack = (MelodyTrack) session.jam().song().tracks().get(clap);
        assertEquals(Drum.CLAP, clapTrack.notes().getFirst().voice());
        assertEquals(1.0, clapTrack.notes().getFirst().beat());

        Path file = directory.resolve("added-drums.yml");
        session.save(file);
        Session restored = new Session();
        restored.open(file);
        assertEquals(Drum.CLAP, restored.rows().get(clap).drum());
        assertEquals(0.8f, restored.rows().get(clap).accents()[4]);
        assertEquals(Drum.OPEN_HAT, restored.rows().get(openHat).drum());

        assertTrue(session.undo());
        assertTrue(session.undo());
        assertTrue(session.undo());
        assertEquals(original, session.rows());
    }

    @Test
    void aFreshWorkspaceHasOnlyAnEditableSilentKit() {
        Session session = new Session();
        session.startEmpty();

        assertEquals(1, session.tracks().size());
        assertInstanceOf(StudioTrack.Drums.class, session.tracks().selected());
        assertFalse(session.rows().isEmpty());
        assertTrue(GridRow.notes(session.rows(), Session.BEATS_PER_BAR, 32).isEmpty());
        assertNull(session.tracks().firstMelody());
        assertEquals(120, session.bpm());
        assertEquals(8, session.bars());
        assertFalse(session.undo());
    }

    @Test
    void demoCanStillBeLoadedAndThenClearedToAFreshWorkspace() {
        Session session = new Session();
        session.startEmpty();
        DemoJam.startIn(session);
        assertEquals(4, session.tracks().size());
        assertFalse(GridRow.notes(session.rows(), Session.BEATS_PER_BAR, 32).isEmpty());

        session.setBpm(93);
        session.setBars(2);
        session.startEmpty();

        assertEquals(1, session.tracks().size());
        assertEquals("", session.chords());
        assertEquals("", session.code());
        assertNull(session.config());
        assertEquals(120, session.bpm());
        assertEquals(8, session.bars());
        assertFalse(session.undo());
    }
}
