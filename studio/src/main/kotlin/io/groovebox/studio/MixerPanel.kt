package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.EngineMonitor
import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.pattern.Loop
import io.groovebox.live.pattern.Note
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.fx.WithFX
import io.groovebox.session.EngineSource
import io.groovebox.ui.Look
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.canvas.Canvas
import javafx.scene.control.Label
import javafx.scene.control.ScrollPane
import javafx.scene.layout.ColumnConstraints
import javafx.scene.layout.GridPane
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.paint.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10

/** A track as the mixer tells it: its level in the script, what plays it, and its effects. */
data class MixerRow(val name: String, val gain: String, val sounds: String, val effects: String) {
    companion object {
        /** A row for each track of [jam], in its order. */
        fun of(jam: LiveJam): List<MixerRow> = jam.tracks.map { track ->
            MixerRow(track.name, decibels(track.gain), listed(track.notes.mapNotNull(::sound)), effects(track))
        }

        /** A gain as a mixer writes it: 1 is 0.0 dB, a half -6.0 dB, and none at all −∞. */
        fun decibels(gain: Float): String =
            if (gain <= 0f) "−∞ dB" else String.format(Locale.ROOT, "%.1f dB", 20 * log10(gain)).replace("-0.0", "0.0")

        private fun sound(note: Note) = when (note) {
            is Synth -> note.name
            is Sample -> note.name
            is Loop -> note.name
            else -> null
        }

        private fun effects(track: LiveTrack): String {
            val onNotes = track.notes.filterIsInstance<WithFX<*>>().flatMap { it.fxs.fxMap.keys }
            return listed(track.fxs.fxMap.keys + onNotes)
        }

        private fun listed(names: Collection<String>) = names.distinct().joinToString(", ").ifEmpty { "–" }
    }
}

/**
 * The tracks as a mixer: a row for each, with how loud it is as it plays, the gain the script gives
 * it, what plays it and its effects. The levels are the engine's own, before the effects.
 */
class MixerPanel {
    private class Strip(val meter: Canvas, val row: List<Node>, var shown: Double = FLOOR)

    private val grid = GridPane()
    private var strips: List<Strip> = emptyList()
    private var live: AudioEngine.LiveSession? = null
    private var monitor: EngineMonitor? = null
    private var source: EngineSource? = null

    /** The rows, which scroll when there are more than fit. */
    val node: Region = ScrollPane(grid).apply {
        id = "studio-mixer"
        styleClass += "mixer"
        isFitToWidth = true
        hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        prefHeight = HEIGHT
        minHeight = HEIGHT
        maxHeight = HEIGHT
    }

    init {
        grid.styleClass += "mixer-rows"
        grid.hgap = 20.0
        fun column(min: Double, grow: Boolean) = ColumnConstraints().apply {
            minWidth = min
            if (grow) hgrow = Priority.SOMETIMES
        }
        grid.columnConstraints.setAll(
            column(80.0, false), column(METER_WIDTH, false), column(70.0, false), column(100.0, true), column(120.0, true))
    }

    /** Shows the tracks of the newest [jam], whose lanes in the engine are those of [lanes]. */
    fun show(jam: LiveJam, lanes: EngineSource) {
        source = lanes
        val rows = MixerRow.of(jam)
        grid.children.clear()
        listOf("track", "level", "gain", "played by", "effects").forEachIndexed { column, title ->
            grid.add(Label(title).apply { styleClass += "mixer-title" }, column, 0)
        }
        strips = rows.mapIndexed { i, row ->
            val meter = Canvas(METER_WIDTH, METER_HEIGHT)
            val cells = listOf(cell(row.name, "mixer-name"), meter, cell(row.gain, "mixer-value"),
                cell(row.sounds, "mixer-text"), cell(row.effects, "mixer-text"))
            grid.addRow(i + 1, *cells.toTypedArray())
            Strip(meter, cells).also(::draw)
        }
        listen()
    }

    /** Takes the levels of what [next] plays, or of nothing when it is null. */
    fun observe(next: AudioEngine.LiveSession?) {
        if (next === live) return
        live?.captureEngine(null)
        live = next
        listen()
    }

    /** Moves the meters on to the engine's latest block. */
    fun refresh() {
        val block = monitor?.latest()
        strips.forEachIndexed { lane, strip ->
            val opacity = if (source?.muted(lane) == true) MUTED_OPACITY else 1.0
            strip.row.forEach { it.opacity = opacity }
            val peak = block?.track(lane)?.maxOf { abs(it) } ?: 0f
            val level = if (peak <= 0f) FLOOR else (20 * log10(peak.toDouble())).coerceIn(FLOOR, 0.0)
            // up at once and down slowly, so a drum is seen that lasts less than a frame
            val next = maxOf(level, strip.shown - FALL)
            if (next == strip.shown) return@forEachIndexed
            strip.shown = next.coerceAtLeast(FLOOR)
            draw(strip)
        }
    }

    // the engine tells the levels of a lane at a time, each of so many of its channels
    private fun listen() {
        val lanes = source
        monitor = null
        val session = live ?: return
        if (lanes != null && lanes.lanes() > 0) {
            val ends = (0 until lanes.lanes()).runningFold(0) { end, lane -> end + lanes.laneChannels(lane) }
            monitor = EngineMonitor(*ends.toIntArray())
        }
        session.captureEngine(monitor)
    }

    private fun draw(strip: Strip) {
        val g = strip.meter.graphicsContext2D
        val cells = 40
        val cell = METER_WIDTH / cells
        val on = (strip.shown - FLOOR) / -FLOOR * cells
        for (i in 0 until cells) {
            g.fill = if (i >= on) Look.CELL_OFF else if (i >= cells * 0.9) LOUD else Look.CELL_ON
            g.clearRect(i * cell, 0.0, cell, METER_HEIGHT)
            g.fillRect(i * cell, 0.0, cell - 2, METER_HEIGHT)
        }
    }

    private fun cell(text: String, style: String) = Label(text).apply {
        styleClass += style
        alignment = Pos.CENTER_LEFT
        minWidth = 0.0
    }

    companion object {
        /** How tall the mixer is. */
        const val HEIGHT = 230.0
        private const val METER_WIDTH = 280.0
        private const val METER_HEIGHT = 12.0

        // the quietest the meters show, and how far they fall in a frame, in dB
        private const val FLOOR = -48.0
        private const val FALL = 0.8
        private const val MUTED_OPACITY = 0.45
        private val LOUD: Color = Color.web(Look.PAD_STRONG)
    }
}
