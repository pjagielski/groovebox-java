package io.groovebox.bench

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Device clock discontinuities must leave real stalls visible. */
class WatchTest {
    @Test
    fun aDeviceClockThatJumpsAheadAndBackDoesNotHideTheNextDropout() {
        val lag = Lag(100.0)
        lag.sample(105.0)
        lag.sample(105.0 - 442_000)
        lag.sample(105.0)
        lag.sample(125.0)

        assertEquals(25.0, lag.maxLagMillis)
        assertEquals(2, lag.clockJumps)
    }
}
