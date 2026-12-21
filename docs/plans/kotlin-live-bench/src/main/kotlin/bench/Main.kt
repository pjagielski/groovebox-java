package bench

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.SampleBank
import io.groovebox.model.Drum
import io.groovebox.model.MelodyTrack
import io.groovebox.model.Song
import io.groovebox.model.Voice
import io.groovebox.session.DemoJam
import io.groovebox.session.Session
import io.groovebox.session.Sounds
import io.groovebox.synth.PitchSynth
import pl.pjagielski.punkt.Metronome
import pl.pjagielski.punkt.config.TrackConfig
import pl.pjagielski.punkt.jam.Tracks
import pl.pjagielski.punkt.live.executeScript
import pl.pjagielski.punkt.live.toValue
import java.io.File
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Supplier
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import io.groovebox.model.Note as GNote
import pl.pjagielski.punkt.pattern.Note as PNote
import pl.pjagielski.punkt.pattern.Sample as PSample
import pl.pjagielski.punkt.pattern.Synth as PSynth

/**
 * Plays DemoJam on the groovebox engine, silently (master gain 0, but everything rendered), while
 * punkt's script loader recompiles live.kts over and over in the same JVM. A sampler thread watches
 * the output line: how full its queue gets at worst, and whether the device fell behind the wall
 * clock, which is what an audible dropout is.
 */
private class Watch(val live: AudioEngine.LiveSession) {
    @Volatile var running = true
    // over the current window
    @Volatile var minQueued = Double.MAX_VALUE
    @Volatile var maxRender = 0.0
    @Volatile var lowSamples = 0
    // since the start
    @Volatile var maxLag = 0.0
    var lag0 = Double.NaN
    var blockMillis = 0.0

    fun lag(): Double = System.nanoTime() / 1e6 - live.playedSeconds() * 1000.0

    val thread: Thread = Thread.ofPlatform().name("watch").daemon().unstarted {
        while (running) {
            val d = live.diagnostics()
            blockMillis = d.bufferMillis() / 8.0
            if (d.queuedMillis() < minQueued) minQueued = d.queuedMillis()
            if (d.renderMillis() > maxRender) maxRender = d.renderMillis()
            if (d.queuedMillis() < AudioEngine.DEFAULT_BLOCK_SIZE * 1000.0 / AudioEngine.DEFAULT_SAMPLE_RATE) lowSamples++
            if (!lag0.isNaN()) {
                val grown = lag() - lag0
                if (grown > maxLag) maxLag = grown
            }
            Thread.sleep(1)
        }
    }

    fun reset(): Triple<Double, Double, Int> {
        val r = Triple(minQueued, maxRender, lowSamples)
        minQueued = Double.MAX_VALUE; maxRender = 0.0; lowSamples = 0
        return r
    }
}

private fun drumOf(name: String) = when {
    name.startsWith("bd") -> Drum.KICK
    name.startsWith("clap") -> Drum.CLAP
    name.startsWith("hat") -> Drum.CLOSED_HAT
    else -> Drum.SNARE
}

/** punkt's notes as groovebox tracks: the samples on one drum track, each synth on its own. */
private fun toTracks(notes: List<PNote>, beats: Double, synths: Map<String, PitchSynth>): List<Pair<MelodyTrack, PitchSynth>> {
    val drums = notes.filterIsInstance<PSample>().map {
        GNote(it.beat, drumOf(it.name), 0.25, it.amp.coerceIn(0f, 1f))
    }
    val result = mutableListOf(MelodyTrack(drums, beats, 1f) to synths.getValue("tr808"))
    notes.filterIsInstance<PSynth>().groupBy { it.name }.forEach { (name, ns) ->
        val melody = ns.map { GNote(it.beat, Voice.Pitch(it.midinote.compute(0)), it.duration, it.amp.coerceIn(0f, 1f)) }
        result += MelodyTrack(melody, beats, 1f) to (synths[name] ?: synths.getValue("tr808"))
    }
    return result
}

fun main(args: Array<String>) {
    fun opt(name: String, def: String) = args.indexOf("--$name").let { if (it >= 0) args[it + 1] else def }
    val buffer = AudioEngine.OutputBuffer.valueOf(opt("buffer", "EIGHT_BLOCKS"))
    val reloads = opt("reloads", "30").toInt()
    val baselineSec = opt("baseline", "15").toLong()
    val pauseMs = opt("pause", "1500").toLong()
    val label = opt("label", "run")
    val script = File(opt("script", "live.kts"))
    val original = script.readText()

    val session = Session()
    DemoJam.startIn(session)
    val base = session.jam()
    val synthOf: (String) -> PitchSynth = if (args.contains("--live")) { n -> io.groovebox.session.Instrument.of(n).synth() } else { n -> Sounds.resolveSynth(n) }
    val synths = mapOf("tr808" to synthOf("sub"), "tb303" to synthOf("acid"))
    val extra = AtomicReference<List<Pair<MelodyTrack, PitchSynth>>>(emptyList())
    var cache: Pair<List<Pair<MelodyTrack, PitchSynth>>, AudioEngine.Jam>? = null
    val jams = Supplier {
        val e = extra.get()
        val c = cache
        if (c != null && c.first === e) c.second else {
            val song = Song(base.song().bpm(), base.song().beatsPerBar(), base.song().tracks() + e.map { it.first })
            AudioEngine.Jam(song, base.synths() + e.map { it.second },
                base.channels() + e.map { AudioEngine.Jam.HERE }, 0f).also { cache = e to it }
        }
    }

    val host = BasicJvmScriptingHost()
    val config = TrackConfig(120, 4, Metronome(120, 4), Tracks(emptyMap()))
    if (args.contains("--prewarm")) {
        // the script's tracks are in the jam from its first loop, so no new synth arrives mid-run
        val notes = executeScript(script, host).toValue<(TrackConfig) -> List<PNote>>()(config)
        extra.set(toTracks(notes, 8.0, synths))
    }

    val engine = AudioEngine(SampleBank.load(Path.of("no-samples"), AudioEngine.DEFAULT_SAMPLE_RATE))
    val live = engine.playLive(jams, null, buffer)
    val watch = Watch(live)
    watch.thread.start()
    Thread.sleep(3000) // let the line fill and the JIT settle a little
    watch.lag0 = watch.lag()
    watch.reset()

    println("[$label] buffer=$buffer (${"%.1f".format(live.diagnostics().bufferMillis())} ms), gc=${
        java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().joinToString("/") { it.name }}")

    Thread.sleep(baselineSec * 1000)
    val (bMin, bRender, bLow) = watch.reset()
    println("[$label] baseline ${baselineSec}s: minQueued=%.1f ms maxRender=%.2f ms low=%d lag=%.1f ms"
        .format(bMin, bRender, bLow, watch.maxLag))

    val compileTimes = mutableListOf<Long>()
    var worstMin = Double.MAX_VALUE
    var totalLow = 0
    var worstRender = 0.0
    try {
        for (i in 0 until reloads) {
            script.writeText(original.replace("val variant = 0", "val variant = $i"))
            val t0 = System.nanoTime()
            val func = executeScript(script, host).toValue<(TrackConfig) -> List<PNote>>()
            val notes = func(config)
            extra.set(toTracks(notes, 8.0, synths))
            val ms = (System.nanoTime() - t0) / 1_000_000
            compileTimes += ms
            Thread.sleep(pauseMs)
            val (mn, rn, low) = watch.reset()
            worstMin = minOf(worstMin, mn); totalLow += low; worstRender = maxOf(worstRender, rn)
            println("[$label] reload %2d: compile=%5d ms notes=%3d minQueued=%5.1f ms maxRender=%5.2f ms low=%d lag=%.1f ms"
                .format(i, ms, notes.size, mn, rn, low, watch.maxLag))
        }
    } finally {
        script.writeText(original)
    }
    watch.running = false
    live.failure().ifPresent { println("[$label] render failure: $it") }
    live.close()
    val sorted = compileTimes.sorted()
    println("[$label] SUMMARY compile first=%d median=%d max=%d ms | worst minQueued=%.1f ms (baseline %.1f) | low samples=%d | worst render=%.2f ms | lag growth=%.1f ms"
        .format(compileTimes.first(), sorted[sorted.size / 2], sorted.last(), worstMin, bMin, totalLow, worstRender, watch.maxLag))
}
