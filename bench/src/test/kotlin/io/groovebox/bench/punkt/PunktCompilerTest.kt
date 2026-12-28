package io.groovebox.bench.punkt

import io.groovebox.live.host.Evaluation
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

/** Closing the host must settle a waiting request even while the compiler is occupied. */
class PunktCompilerTest {
    @Test
    fun closeSupersedesWaitingScripts() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val compiler = PunktCompiler {
            started.countDown()
            try {
                release.await(5, SECONDS)
            } catch (_: InterruptedException) {
                // Closing the host interrupts the script already running.
            }
            Evaluation.Failure(emptyList(), null)
        }
        try {
            compiler.evaluate("first")
            assertTrue(started.await(5, SECONDS))
            val waiting = compiler.evaluate("second")
            compiler.close()
            assertSame(Evaluation.Superseded, waiting.get(1, SECONDS))
            assertSame(Evaluation.Superseded, compiler.evaluate("late").get(1, SECONDS))
        } finally {
            release.countDown()
            compiler.close()
        }
    }
}
