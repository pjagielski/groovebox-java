package io.groovebox.bench

import java.io.File
import java.util.Locale

/**
 * The JVM's stop-the-world pauses in one run, read from its `-Xlog:safepoint` log: how many, how
 * many longer than 1 and 5 ms, their total, and the longest with what it was for. A pause longer
 * than what the device has queued is a dropout, whatever the audio thread was doing.
 */
data class Pauses(
    val count: Int,
    val over1ms: Int,
    val over5ms: Int,
    val totalMillis: Double,
    val maxMillis: Double,
    val maxOperation: String,
) {
    override fun toString() = "pauses=%4d  >1ms=%3d  >5ms=%3d  total=%7.1f ms  max=%6.2f ms (%s)"
        .format(Locale.ROOT, count, over1ms, over5ms, totalMillis, maxMillis, maxOperation)

    companion object {
        private val SAFEPOINT = Regex("""Safepoint "([^"]+)".*Total: (\d+) ns""")

        /** The pauses in a safepoint log's [lines]; lines of other kinds are passed over. */
        fun of(lines: Sequence<String>): Pauses {
            var count = 0
            var over1 = 0
            var over5 = 0
            var total = 0.0
            var max = 0.0
            var maxOperation = "none"
            for (line in lines) {
                val match = SAFEPOINT.find(line) ?: continue
                val millis = match.groupValues[2].toLong() / 1e6
                count++
                total += millis
                if (millis > 1) over1++
                if (millis > 5) over5++
                if (millis > max) {
                    max = millis
                    maxOperation = match.groupValues[1]
                }
            }
            return Pauses(count, over1, over5, total, max, maxOperation)
        }

        /** The pauses in the safepoint log [file]. */
        fun of(file: File): Pauses = file.useLines { of(it) }
    }
}
