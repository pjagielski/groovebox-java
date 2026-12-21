package io.groovebox.live.host

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.milliseconds

/**
 * A [ScriptHost] with no compiler, for the studio and its tests before the real one exists. Every
 * line with the word `error` in it is an error from that word to the end of the word, so a
 * test or a person can put one where they want it; a script with none makes a jam with a
 * silent track for each line starting `track`.
 */
class FakeScriptHost : ScriptHost {
    /** Every source asked for, oldest first. */
    val evaluated = mutableListOf<String>()

    override fun evaluate(source: String): CompletableFuture<Evaluation> {
        evaluated += source
        return CompletableFuture.completedFuture(evaluateNow(source))
    }

    private fun evaluateNow(source: String): Evaluation {
        val timings = Timings(compile = 1.milliseconds, run = 0.milliseconds)
        val lines = source.lines()
        val errors = lines.flatMapIndexed { index, text ->
            WORD.findAll(text).map {
                Diagnostic(Diagnostic.Severity.ERROR, "fake error", index + 1, it.range.first + 1,
                    index + 1, it.range.last + 2)
            }.toList()
        }
        if (errors.isNotEmpty()) return Evaluation.Failure(errors, timings)
        val tracks = lines.map { it.trim() }.filter { it.startsWith("track") }
            .mapIndexed { index, _ -> LiveTrack("track ${index + 1}", emptyList()) }
        return Evaluation.Success(LiveJam(120.0, 4.0, tracks), timings)
    }

    private companion object {
        val WORD = Regex("""\berror\b""")
    }
}
