package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.Timings
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.time.Duration

/**
 * The words of the transport bar and the status line, worked out apart from the window so they
 * can be tested without one.
 */
object Readouts {
    /** "Bar 2 / 4 · Beat 3" at [position] in the loop, or dashes while nothing plays. */
    fun barAndBeat(position: AudioEngine.Position?): String {
        if (position == null) return "Bar – · Beat –"
        val perBar = position.song().beatsPerBar()
        val beat = position.beat().coerceAtLeast(0.0)
        val bars = ceil(position.lengthBeats() / perBar).toInt().coerceAtLeast(1)
        val bar = (floor(beat / perBar).toInt() + 1).coerceAtMost(bars)
        val inBar = floor(beat - (bar - 1) * perBar).toInt() + 1
        return "Bar $bar / $bars · Beat $inBar"
    }

    /** "120 BPM", without a fraction unless the tempo has one. */
    fun bpm(bpm: Double): String =
        if (bpm == floor(bpm)) "${bpm.toInt()} BPM" else "%.1f BPM".format(bpm)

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
