package io.groovebox.bench

import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The suite must leave a report even when the child JVMs fail. */
class SuiteTest {
    @Test
    fun aCompletedRunKeepsItsSummary(@TempDir out: File) {
        val summary = benchLine("g1-8", 75.3, "SUMMARY compile first=1")
        runSuite(arrayOf("--out", out.path, "--only", "g1-8")) { _, output, _ ->
            output.writeText(summary)
            0
        }
        assertTrue(summary in out.resolve("report.txt").readText())
    }

    @Test
    fun aStoppedRendererInvalidatesTheMeasurementAndItsCauseReachesTheReport(@TempDir out: File) {
        val args = arrayOf("--out", out.path, "--only", "g1-8")
        val failure = IllegalStateException("line stopped")
        val lines = mutableListOf<String>()
        val stopped = assertThrows(IllegalStateException::class.java) {
            checkRendering(failure) { lines += benchLine("g1-8", 20.1, it) }
        }
        assertSame(failure, stopped.cause)
        assertThrows(IllegalStateException::class.java) {
            runSuite(args) { _, output, _ ->
                output.writeText(lines.joinToString("\n"))
                1
            }
        }
        val report = out.resolve("report.txt").readText()
        assertTrue("[g1-8] 20.1s SUMMARY INVALID" in report)
        assertTrue("line stopped" in report)
    }

    @Test
    fun aFailedRunCannotBeHiddenByALaterSuccess(@TempDir out: File) {
        val args = arrayOf("--out", out.path, "--only", "g1-8,g1-2")
        assertThrows(IllegalStateException::class.java) {
            runSuite(args) { _, output, _ ->
                output.writeText(benchLine(output.nameWithoutExtension, 75.3, "SUMMARY compile first=1"))
                if (output.name == "g1-8.txt") 3 else 0
            }
        }
        val report = out.resolve("report.txt").readText()
        assertTrue("[g1-8] exit code 3" in report)
        assertTrue("[g1-2] 75.3s SUMMARY" in report)
    }

    @Test
    fun aTimeoutFailsEvenIfTheSummaryWasPrinted(@TempDir out: File) {
        val args = arrayOf("--out", out.path, "--only", "g1-8", "--timeout", "2")
        assertThrows(IllegalStateException::class.java) {
            runSuite(args) { _, output, _ ->
                output.writeText(benchLine("g1-8", 75.3, "SUMMARY compile first=1"))
                null
            }
        }
        assertTrue("[g1-8] timed out after 2 s" in out.resolve("report.txt").readText())
    }

    @Test
    fun aZeroExitCodeNeedsASummary(@TempDir out: File) {
        val args = arrayOf("--out", out.path, "--only", "g1-8")
        assertThrows(IllegalStateException::class.java) {
            runSuite(args) { _, output, _ ->
                output.writeText("[g1-8] script failed before SUMMARY")
                0
            }
        }
        assertTrue("[g1-8] no summary" in out.resolve("report.txt").readText())
    }
}
