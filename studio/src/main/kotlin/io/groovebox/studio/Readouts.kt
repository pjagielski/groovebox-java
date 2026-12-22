package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.Timings
import java.util.Locale
import kotlin.math.floor
import kotlin.time.Duration

/**
 * The words of the transport bar and the status line, worked out apart from the window so they
 * can be tested without one.
 */
object Readouts {
    /**
     * "2.3", the bar and the beat in it at [beat] of the loop of [jam], or dashes while nothing plays
     * and [beat] is negative. The engine's loop may be several of the jam's; the bars are the jam's.
     */
    fun barAndBeat(jam: LiveJam, beat: Double): String {
        if (beat < 0) return "–.–"
        val now = beat - floor(beat / jam.lengthBeats) * jam.lengthBeats
        val bar = floor(now / jam.beatsPerBar).toInt()
        return "${bar + 1}.${floor(now - bar * jam.beatsPerBar).toInt() + 1}"
    }

    /** "120", without a fraction unless the tempo has one. */
    fun bpm(bpm: Double): String = if (bpm == floor(bpm)) "${bpm.toInt()}" else "%.1f".format(Locale.ROOT, bpm)

    /**
     * How hard the engine works, "Render 1.9 of 11.6 ms, queue 71 of 93 ms": the time the last
     * block took of the time it lasts, and how much is waiting to be heard. Nothing while stopped.
     */
    fun load(readings: AudioEngine.AudioDiagnostics?): String {
        if (readings == null) return ""
        val block = AudioEngine.DEFAULT_BLOCK_SIZE * 1000.0 / AudioEngine.DEFAULT_SAMPLE_RATE
        // not a number until the first block is ready
        val render = if (readings.renderMillis().isNaN()) "–" else "%.1f".format(Locale.ROOT, readings.renderMillis())
        return "Render $render of %.1f ms, queue %.0f of %.0f ms".format(
            Locale.ROOT, block, readings.queuedMillis(), readings.bufferMillis())
    }

    /** What came of an evaluation, for the status line: how long it took, and what went wrong. */
    fun status(evaluation: Evaluation, takenNow: Boolean = false): String = when (evaluation) {
        is Evaluation.Success -> buildString {
            append(if (takenNow) "Playing now" else "Playing from the next loop")
            append(" · ").append(timings(evaluation.timings))
            val warnings = evaluation.warnings.size
            if (warnings > 0) append(" · ").append(count(warnings, "warning"))
        }
        is Evaluation.Failure -> buildString {
            val errors = evaluation.diagnostics.count { it.severity == Diagnostic.Severity.ERROR }
            append(count(errors, "error"))
            evaluation.diagnostics.firstOrNull { it.severity == Diagnostic.Severity.ERROR }?.let {
                append(": ").append(where(it)).append(it.message)
            }
            evaluation.timings?.let { append(" · ").append(timings(it)) }
            append(" · the old jam plays on")
        }
        Evaluation.Superseded -> "Superseded by a newer evaluation"
    }

    private fun where(d: Diagnostic) = when {
        d.line == null -> ""
        d.column == null -> "line ${d.line}: "
        else -> "${d.line}:${d.column}: "
    }

    private fun timings(timings: Timings) =
        "compiled in ${millis(timings.compile)}, ran in ${millis(timings.run)}"

    private fun millis(duration: Duration) = "${duration.inWholeMilliseconds} ms"

    private fun count(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"
}
