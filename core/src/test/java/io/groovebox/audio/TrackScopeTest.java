package io.groovebox.audio;

import io.groovebox.session.DemoJam;
import io.groovebox.session.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class TrackScopeTest {
    private static final int BLOCK = 512;

    @Test
    void aWindowIsTheLastFramesOfEachTrackAndTheMix() {
        var meters = new LevelMeters(BLOCK);
        var scope = new TrackScope(0, 2, 3);
        var windows = new float[scope.windows()][TrackScope.FRAMES];
        assertFalse(scope.copyLatest(windows));
        // round the ring more than once
        int blocks = 150;
        for (int block = 0; block < blocks; block++) {
            meters.begin(3);
            float value = block + 1;
            for (int frame = 0; frame < BLOCK; frame++) {
                // the first two are rows of one kit
                meters.add(0, frame, value, value);
                meters.add(1, frame, value, 0);
                meters.add(2, frame, -value, -value);
            }
            var mix = new float[BLOCK * 2];
            Arrays.fill(mix, value * 10);
            scope.accept(meters, mix);
        }
        assertTrue(scope.copyLatest(windows));
        int first = blocks - TrackScope.FRAMES / BLOCK + 1;
        for (int frame = 0; frame < TrackScope.FRAMES; frame++) {
            float value = first + frame / BLOCK;
            assertEquals(value * 1.5f, windows[0][frame]);
            assertEquals(-value, windows[1][frame]);
            assertEquals(value * 10, windows[2][frame]);
        }
        assertFalse(scope.copyLatest(windows), "there is nothing new");
    }

    @Test
    void whatIsNotPlayedYetIsSilence() {
        var meters = new LevelMeters(BLOCK);
        meters.begin(1);
        var scope = new TrackScope(0, 1);
        var windows = new float[2][TrackScope.FRAMES];
        Arrays.fill(windows[1], 9);
        var mix = new float[BLOCK * 2];
        Arrays.fill(mix, 1);
        scope.accept(meters, mix);
        assertTrue(scope.copyLatest(windows));
        assertEquals(0, windows[1][TrackScope.FRAMES - BLOCK - 1]);
        assertEquals(1, windows[1][TrackScope.FRAMES - BLOCK]);
    }

    /** The tracks are taken after their effects: together they are the mix, which the tap leaves as it was. */
    @Test
    void theTracksOfAJamAddUpToItsMix(@TempDir Path empty) throws Exception {
        float[] plain = render(empty, null);
        var session = new Session();
        DemoJam.startIn(session);
        int tracks = session.jam().song().tracks().size();
        int[] each = new int[tracks + 1];
        Arrays.setAll(each, i -> i);
        var scope = new TrackScope(each);
        float[] tapped = render(empty, scope);
        assertArrayEquals(plain, tapped);

        var windows = new float[scope.windows()][TrackScope.FRAMES];
        assertTrue(scope.copyLatest(windows));
        float loudest = 0;
        for (int frame = 0; frame < TrackScope.FRAMES; frame++) {
            float sum = 0;
            for (int track = 0; track < tracks; track++) sum += windows[track][frame];
            assertEquals(windows[tracks][frame], sum * session.jam().masterGain(), 1e-4);
            loudest = Math.max(loudest, Math.abs(sum));
        }
        assertTrue(loudest > .05);
    }

    private static float[] render(Path empty, TrackScope scope) throws Exception {
        var session = new Session();
        DemoJam.startIn(session);
        var renderer = new AudioEngine(SampleBank.load(empty, AudioEngine.DEFAULT_SAMPLE_RATE)).liveRenderer(session::jam, false);
        renderer.captureTracks(scope);
        var mix = new float[BLOCK * 2];
        for (int block = 0; block < 200; block++) renderer.renderNext(mix);
        return mix;
    }
}
