package io.groovebox.ui;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LabelRowsTest {
    @Test
    void aLabelInTheWayOfAnotherGoesUnderIt() {
        var rows = new LabelRows(17);
        assertEquals(100, rows.place(10, 100, 50));
        assertEquals(117, rows.place(40, 95, 50));
        assertEquals(100, rows.place(200, 100, 50), "one further along is not in the way");
        assertEquals(134, rows.place(30, 110, 50), "and under both if both are");
    }

    /** Placed one after another as the levels move, whose sums are not exact, it hung the window once. */
    @Test
    void anyLabelsArePlacedAndNoneOverAnother() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            var random = new Random(1);
            for (int run = 0; run < 20_000; run++) {
                var rows = new LabelRows(17);
                double[][] placed = new double[5][];
                for (int i = 0; i < placed.length; i++) {
                    double x = random.nextDouble() * 200;
                    placed[i] = new double[] {x, rows.place(x, 74 + random.nextDouble() * 60, 70)};
                    for (int j = 0; j < i; j++) {
                        boolean apart = Math.abs(placed[i][0] - placed[j][0]) >= 70
                                || Math.abs(placed[i][1] - placed[j][1]) >= 17 - 1e-9;
                        assertTrue(apart, "run " + run);
                    }
                }
            }
        });
    }
}
