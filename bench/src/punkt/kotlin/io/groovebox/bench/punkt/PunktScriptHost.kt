package io.groovebox.bench.punkt

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.ScriptHost
import io.groovebox.live.host.Timings
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import pl.pjagielski.punkt.Metronome
import pl.pjagielski.punkt.config.TrackConfig
import pl.pjagielski.punkt.jam.Tracks
import pl.pjagielski.punkt.live.executeScript
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.valueOrNull
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.time.Duration.Companion.nanoseconds
import pl.pjagielski.punkt.pattern.Note as PunktNote
import pl.pjagielski.punkt.pattern.Sample as PunktSample
import pl.pjagielski.punkt.pattern.Synth as PunktSynth

/**
 * A [ScriptHost] on punkt's own script loader, which is what the bench measured before live-host
 * existed: a script in punkt's DSL that evaluates to `(TrackConfig) -> List<Note>`, compiled by
 * `executeScript` with one scripting host for the whole run, as punkt does. Its notes become a
 * [LiveJam] of [loopBeats]: the samples on one track, `drums`, and each synth on a track of its
 * own name.
 */
class PunktScriptHost(private val loopBeats: Double = 8.0) : ScriptHost {
    private val host = BasicJvmScriptingHost()
    private val config = TrackConfig(120, 4, Metronome(120, 4), Tracks(emptyMap()))
    private val compiler = Executors.newSingleThreadExecutor { Thread(it, "punkt-compile").apply { isDaemon = true } }
    private val latest = AtomicLong()
    // executeScript reads a file; one of our own, so the script asked for is left as it is
    private val file = File.createTempFile("bench", ".kts").apply { deleteOnExit() }

    override fun evaluate(source: String): CompletableFuture<Evaluation> {
        val request = latest.incrementAndGet()
        return CompletableFuture.supplyAsync({
            if (request != latest.get()) Evaluation.Superseded else evaluateNow(source)
        }, compiler)
    }

    private fun evaluateNow(source: String): Evaluation {
        val t0 = System.nanoTime()
        return try {
            file.writeText(source)
            val result = executeScript(file, host)
            val t1 = System.nanoTime()
            val value = result.valueOrNull()?.returnValue
            if (result is ResultWithDiagnostics.Failure || value !is ResultValue.Value) {
                val reported = result.reports.filter { it.severity >= ScriptDiagnostic.Severity.ERROR }.map(::diagnostic)
                val thrown = (value as? ResultValue.Error)?.let { listOf(Diagnostic(Diagnostic.Severity.ERROR, it.error.toString())) }
                return Evaluation.Failure(reported + thrown.orEmpty(), Timings((t1 - t0).nanoseconds, 0.nanoseconds))
            }
            @Suppress("UNCHECKED_CAST")
            val notes = (value.value as (TrackConfig) -> List<PunktNote>)(config)
            val jam = jamOf(notes)
            Evaluation.Success(jam, Timings((t1 - t0).nanoseconds, (System.nanoTime() - t1).nanoseconds))
        } catch (e: Exception) {
            Evaluation.Failure(listOf(Diagnostic(Diagnostic.Severity.ERROR, e.toString())), null)
        }
    }

    private fun jamOf(notes: List<PunktNote>): LiveJam {
        val samples = notes.filterIsInstance<PunktSample>().map { Sample(it.beat, it.duration, it.name, it.amp) }
        val synths = notes.filterIsInstance<PunktSynth>().groupBy { it.name }.map { (name, ns) ->
            LiveTrack(name, ns.map { Synth(it.beat, it.duration, it.name, TimeVarMidiNote(it.midinote.values), it.amp) })
        }
        return LiveJam(config.bpm.toDouble(), loopBeats, listOf(LiveTrack("drums", samples)) + synths)
    }

    private fun diagnostic(d: ScriptDiagnostic) = Diagnostic(
        if (d.severity >= ScriptDiagnostic.Severity.ERROR) Diagnostic.Severity.ERROR else Diagnostic.Severity.WARNING,
        d.message, d.location?.start?.line, d.location?.start?.col, d.location?.end?.line, d.location?.end?.col,
    )

    override fun close() {
        compiler.shutdownNow()
    }
}
