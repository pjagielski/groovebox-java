package io.groovebox.bench

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The pause summary reads JDK 25's safepoint log as it is written. */
class PausesTest {
    @Test
    fun `sums the pauses and names the longest`() {
        val log = """
            [0.101s][info][safepoint] Safepoint "ICBufferFull", Time since last: 101 ns, Reaching safepoint: 20000 ns, Cleanup: 1000 ns, At safepoint: 400000 ns, Total: 421000 ns
            [0.500s][info][gc] Using G1
            [1.200s][info][safepoint] Safepoint "G1CollectForAllocation", Time since last: 1000 ns, Reaching safepoint: 50000 ns, Cleanup: 1000 ns, At safepoint: 27950000 ns, Total: 28001000 ns
            [2.000s][info][safepoint] Safepoint "G1PauseRemark", Time since last: 1000 ns, Reaching safepoint: 10000 ns, Cleanup: 1000 ns, At safepoint: 2989000 ns, Total: 3000000 ns
        """.trimIndent()

        val pauses = Pauses.of(log.lineSequence())

        assertEquals(3, pauses.count)
        assertEquals(2, pauses.over1ms)
        assertEquals(1, pauses.over5ms)
        assertEquals(31.422, pauses.totalMillis, 1e-9)
        assertEquals(28.001, pauses.maxMillis, 1e-9)
        assertEquals("G1CollectForAllocation", pauses.maxOperation)
    }

    @Test
    fun `a log with no pauses has none`() {
        assertEquals(Pauses(0, 0, 0, 0.0, 0.0, "none"), Pauses.of(sequenceOf("[0.1s][info][gc] Using ZGC")))
    }
}
