package io.groovebox.studio

import io.groovebox.ui.Look
import javafx.geometry.VPos
import javafx.scene.canvas.Canvas
import javafx.scene.canvas.GraphicsContext
import javafx.scene.layout.Pane
import javafx.scene.text.Font
import javafx.scene.text.TextAlignment
import java.util.Locale

/**
 * The box's screen in the studio: green on black, a bar at a time, the drums a row of steps for
 * each drum and a melody a piano roll, with the playhead running over it. It is drawn as the
 * box's own screen is, with its colours, fonts and margins, but as wide as the code above it.
 */
class TrackScreen {
    private val canvas = Canvas(0.0, HEIGHT)

    /** The screen, to put under the code; it takes the width it is given. */
    val node: Pane = object : Pane(canvas) {
        override fun layoutChildren() {
            canvas.width = width
        }
    }.apply {
        minHeight = HEIGHT
        prefHeight = HEIGHT
        maxHeight = HEIGHT
        styleClass += "track-screen"
    }

    /**
     * Draws [preview] at [beat] of playing, or its [shownBar] while nothing plays and [beat] is
     * negative; with no preview, a screen that says the script has made no tracks yet.
     */
    fun draw(preview: TrackPreview?, beat: Double, shownBar: Int) {
        val playing = beat >= 0
        val bar = if (playing) preview?.barAt(beat) ?: 0 else shownBar
        val g = canvas.graphicsContext2D
        g.clearRect(0.0, 0.0, canvas.width, HEIGHT)
        if (preview == null) {
            begin(g, "no tracks yet: Ctrl+Enter plays the script")
            return
        }
        val inLoop = Math.floorMod(bar, preview.bars)
        val title = preview.name.lowercase(Locale.ROOT) + (if (preview.muted) " · muted" else "")
        begin(g, title)
        g.font = SMALL
        g.fill = Look.SCREEN_DIM
        g.textAlign = TextAlignment.RIGHT
        g.fillText("bar ${inLoop + 1}/${preview.bars}", right() , 16.0)
        when (preview) {
            is DrumPreview -> drums(g, preview, inLoop, if (playing) beat else -1.0)
            is MelodyPreview -> melody(g, preview, bar, inLoop, if (playing) beat else -1.0)
        }
        beatNumbers(g, preview)
    }

    private fun drums(g: GraphicsContext, preview: DrumPreview, bar: Int, beat: Double) {
        val cell = (right() - LEFT) / preview.steps
        val rowHeight = minOf(26.0, (BOTTOM - TOP) / maxOf(1, preview.rows.size))
        // the step sounding, in the bar of the loop it sounds in
        val current = if (beat < 0) -1 else
            ((beat - preview.barAt(beat) * preview.beatsPerBar.toDouble()) * TrackPreview.STEPS_PER_BEAT).toInt()
        preview.rows.forEachIndexed { index, row ->
            val y = TOP + index * rowHeight
            g.font = SMALL
            g.fill = Look.SCREEN_DIM
            g.textAlign = TextAlignment.LEFT
            g.fillText(row.name, 14.0, y + rowHeight / 2)
            row.steps(bar, preview.beatsPerBar).forEachIndexed { step, amp ->
                val now = step == current
                g.fill = when {
                    amp > 0 && now -> Look.SCREEN_TEXT
                    amp > 0 -> if (amp < STRONG) Look.CELL_SOFT else Look.CELL_ON
                    now -> Look.CELL_NOW
                    else -> Look.CELL_OFF
                }
                g.fillRoundRect(LEFT + step * cell + 1, y + 2, cell - 3, rowHeight - 6, 3.0, 3.0)
            }
        }
    }

    private fun melody(g: GraphicsContext, preview: MelodyPreview, bar: Int, inLoop: Int, beat: Double) {
        val range = preview.range
        val rowHeight = (BOTTOM - TOP) / (range.last - range.first + 1)
        val beatWidth = (right() - LEFT) / preview.beatsPerBar
        for (pitch in range) {
            val y = BOTTOM - (pitch - range.first + 1) * rowHeight
            // the black keys darker, so the roll reads as a keyboard
            g.fill = when {
                Math.floorMod(pitch, 12) in BLACK_KEYS -> Look.SCREEN
                (pitch - range.first) % 2 == 0 -> Look.SCREEN_ROW
                else -> Look.SCREEN_ROW_OTHER
            }
            g.fillRect(LEFT, y, right() - LEFT, rowHeight)
        }
        g.font = SMALL
        g.textAlign = TextAlignment.LEFT
        g.fill = Look.SCREEN_DIM
        g.fillText(nameOf(range.last), 14.0, TOP + 6)
        g.fillText(nameOf(range.first), 14.0, BOTTOM - 4)

        val from = inLoop * preview.beatsPerBar.toDouble()
        val to = from + preview.beatsPerBar
        // the beat within the loop's bar, for what sounds now
        val loopBeat = if (beat < 0) -1.0 else from + beat - preview.barAt(beat) * preview.beatsPerBar.toDouble()
        for (note in preview.inBar(inLoop)) {
            val pitch = note.pitch(bar)
            if (pitch !in range) continue
            val end = note.beat + note.length
            val x0 = LEFT + (maxOf(note.beat, from) - from) * beatWidth
            val x1 = LEFT + (minOf(end, to) - from) * beatWidth
            val y = BOTTOM - (pitch - range.first + 1) * rowHeight
            val sounding = loopBeat >= note.beat && loopBeat < end
            g.fill = if (sounding) Look.SCREEN_TEXT else if (note.amp < STRONG) Look.CELL_SOFT else Look.CELL_ON
            g.fillRoundRect(x0 + 1, y + 1, maxOf(2.0, x1 - x0 - 2), maxOf(2.0, rowHeight - 2), 3.0, 3.0)
        }
        if (loopBeat >= 0) {
            val x = LEFT + (loopBeat - from) * beatWidth
            g.stroke = Look.PLAYHEAD
            g.lineWidth = 2.0
            g.strokeLine(x, TOP - 2, x, BOTTOM)
        }
    }

    private fun begin(g: GraphicsContext, title: String) {
        g.fill = Look.SCREEN
        g.fillRoundRect(0.0, 0.0, canvas.width, HEIGHT, 10.0, 10.0)
        g.textBaseline = VPos.CENTER
        g.font = TEXT
        g.fill = Look.SCREEN_TEXT
        g.textAlign = TextAlignment.LEFT
        g.fillText(title, 14.0, 16.0)
    }

    // the beats numbered as the box numbers its pads: 1, 5, 9, 13
    private fun beatNumbers(g: GraphicsContext, preview: TrackPreview) {
        val cell = (right() - LEFT) / preview.steps
        g.font = SMALL
        g.fill = Look.SCREEN_DIM
        g.textAlign = TextAlignment.CENTER
        for (step in 0 until preview.steps step TrackPreview.STEPS_PER_BEAT) {
            g.fillText((step + 1).toString(), LEFT + step * cell + cell / 2, HEIGHT - 12)
        }
    }

    private fun right() = canvas.width - 16

    companion object {
        /** The box's screen is this tall; the studio's is as wide as the code. */
        const val HEIGHT = 200.0
        private const val LEFT = 80.0
        private const val TOP = 34.0
        private const val BOTTOM = HEIGHT - 26
        // below this a hit or a note is drawn soft, as the box draws a soft pad
        private const val STRONG = 0.6f
        private val BLACK_KEYS = setOf(1, 3, 6, 8, 10)
        private val TEXT = Font.font("Consolas", 13.0)
        private val SMALL = Font.font("Consolas", 11.0)
        private val NAMES = listOf("c", "c#", "d", "d#", "e", "f", "f#", "g", "g#", "a", "a#", "b")

        /** A pitch by name and octave, as the box names it: 60 is c4. */
        fun nameOf(pitch: Int) = NAMES[Math.floorMod(pitch, 12)] + (Math.floorDiv(pitch, 12) - 1)
    }
}
