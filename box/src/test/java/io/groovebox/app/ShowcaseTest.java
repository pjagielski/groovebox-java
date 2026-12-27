package io.groovebox.app;

import io.groovebox.session.DemoJam;
import io.groovebox.session.Session;
import org.junit.jupiter.api.Test;

import static io.groovebox.app.Showcase.Cue.*;
import static org.junit.jupiter.api.Assertions.*;

class ShowcaseTest {
    @Test
    void buildsTheRealDemoOneTrackPerBar() {
        var session = new Session();
        DemoJam.startIn(session);
        assertEquals(44, Showcase.LENGTH * 60 / session.bpm());
        var order = new int[] {0, Showcase.BASS, Showcase.PAD, Showcase.LEAD};
        var names = new String[] {"Drums", "Bass", "Pad", "Lead"};
        for (int bar = 0; bar < order.length; bar++) {
            new Showcase(bar * 4).mix(session);
            for (int i = 0; i < order.length; i++) {
                assertEquals(names[i], session.tracks().get(order[i]).name());
                assertEquals(i <= bar, session.heard(order[i]), names[i]);
            }
        }
    }

    @Test
    void followsTheOutputClockAcrossLoopsAndSkippedUiFrames() {
        assertEquals(DRUMS, new Showcase(0).cue());
        assertEquals(SYNTH, new Showcase(31.99).cue());
        assertEquals(XY, new Showcase(32).cue());
        assertEquals(STUTTER, new Showcase(40.9).cue());
        assertEquals(SCATTER, new Showcase(42).cue());
        assertEquals(SCOPE, new Showcase(49).cue());
        assertEquals(ENGINE, new Showcase(64).cue());
        assertEquals(MIX, new Showcase(87.9).cue());
        assertEquals(END, new Showcase(89).cue());
    }

    @Test
    void filterSweepsReturnToNeutralBeforeTheNextEffect() {
        for (int[] phrase : new int[][] {{16, 32}, {32, 40}, {48, 64}}) {
            int start = phrase[0], end = phrase[1];
            assertEquals(0, new Showcase(start).sweep());
            assertEquals(1, new Showcase((start + end) / 2.0).sweep());
            assertEquals(0, new Showcase(end - 0.001).sweep(), 0.00001);
            assertEquals(0, new Showcase(end).sweep());
        }
    }

    @Test
    void aLatePulseStillBringsInEveryPartAndTheLastBarFadesOut() {
        var session = new Session();
        DemoJam.startIn(session);
        new Showcase(0).mix(session);
        new Showcase(19).mix(session);
        for (int track = 0; track < 4; track++) assertTrue(session.heard(track));
        assertEquals(1, session.masterGain());
        new Showcase(87).mix(session);
        assertEquals(0.5, session.masterGain(), 0.001);
        new Showcase(88).mix(session);
        assertEquals(0, session.masterGain());
    }
}
