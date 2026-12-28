package io.groovebox.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class EngineViewTest {
    @Test
    void aJamWithNoTracksHasNothingToListenTo() {
        assertNull(EngineView.monitorOf(new int[]{0}), "a script may make none");
        assertNotNull(EngineView.monitorOf(new int[]{0, 2, 3}));
    }
}
