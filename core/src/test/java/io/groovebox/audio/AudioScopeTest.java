package io.groovebox.audio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioScopeTest {
    private static final int HALF = AudioScope.FRAMES / 2;

    @Test
    void successiveWindowsOverlapWithoutRepeatingARead() {
        var scope = new AudioScope();
        var window = new float[AudioScope.FRAMES * 2];
        scope.accept(stereo(0, HALF));
        assertFalse(scope.copyLatest(window));
        scope.accept(stereo(HALF, HALF));
        assertTrue(scope.copyLatest(window));
        assertWindow(window, 0);
        assertFalse(scope.copyLatest(window));

        scope.accept(stereo(2 * HALF, HALF));
        assertTrue(scope.copyLatest(window));
        assertWindow(window, HALF);
    }

    @Test
    void aSlowReaderGetsTheLatestCompleteWindow() {
        var scope = new AudioScope();
        var window = new float[AudioScope.FRAMES * 2];
        scope.accept(stereo(0, 5 * HALF + 97));
        assertTrue(scope.copyLatest(window));
        assertWindow(window, 3 * HALF);

        scope.accept(stereo(5 * HALF + 97, HALF - 97));
        assertTrue(scope.copyLatest(window));
        assertWindow(window, 4 * HALF);
    }

    private static float[] stereo(int start, int frames) {
        var data = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            data[i * 2] = start + i + 1;
            data[i * 2 + 1] = -data[i * 2];
        }
        return data;
    }

    private static void assertWindow(float[] window, int start) {
        for (int i = 0; i < AudioScope.FRAMES; i++) {
            assertEquals((float) (start + i + 1), window[i * 2]);
            assertEquals((float) -(start + i + 1), window[i * 2 + 1]);
        }
    }
}
