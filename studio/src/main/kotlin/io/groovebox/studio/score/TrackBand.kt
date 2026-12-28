package io.groovebox.studio.score

import io.groovebox.studio.score.BarRuler.Companion.LEFT
import io.groovebox.studio.score.BarRuler.Companion.RIGHT
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Group
import javafx.scene.canvas.Canvas
import javafx.scene.canvas.GraphicsContext
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.Tooltip
import javafx.scene.input.MouseEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.scene.shape.Polygon
import javafx.scene.shape.Rectangle
import javafx.scene.paint.Color
import kotlin.math.floor

/**
 * A track as a band of the score: its name and what it is playing, then its whole loop from left
 * to right, the drums a row each and the melody by pitch, with the playhead running over it. What
 * sounds is lit, as the words it is written at are lit in the code under the band.
 *
 * A click on the name calls [toggle], which folds the track's code away; a band with none is a track
 * the script does not make by name, and there is nothing to fold. The button beside the name calls
 * [roll], which hides the notes or shows them; without them the band is a strip with the name.
 */
class TrackBand(val name: String, toggle: (() -> Unit)?, roll: () -> Unit) : Region() {
    private val arrow = Polygon()
    private val playing = Label().apply { styleClass += "band-playing" }
    private val header = Button().apply {
        styleClass += "band-header"
        id = "studio-band-$name"
        accessibleText = name
        val title = Label(this@TrackBand.name).apply { styleClass += "band-name" }
        arrow.styleClass += "band-arrow"
        val hold = HBox(arrow).apply {
            minWidth = 12.0
            alignment = Pos.CENTER
        }
        val named = HBox(6.0, hold, title).apply { alignment = Pos.CENTER_LEFT }
        graphic = VBox(named, playing).apply { alignment = Pos.CENTER_LEFT }
        VBox.setMargin(playing, Insets(0.0, 0.0, 0.0, 18.0))
        // the band is as wide as the numbers and the letters are not, so what does not fit ends in dots
        listOf(title, playing).forEach { it.maxWidth = LEFT - 44 }
        if (toggle == null) isDisable = true else setOnAction { toggle() }
    }

    // three notes of a roll, dim while there are none to see
    private val rollButton = Button().apply {
        styleClass += "band-roll"
        id = "studio-roll-$name"
        graphic = Group(Rectangle(0.0, 6.0, 5.0, 2.5), Rectangle(4.0, 0.0, 5.0, 2.5), Rectangle(8.0, 3.0, 5.0, 2.5))
            .apply { children.forEach { it.styleClass += "band-roll-note" } }
        setOnAction { roll() }
    }

    // the notes are drawn when they change, and what moves is drawn over them on every frame
    private val still = Canvas(0.0, HEIGHT)
    private val moving = Canvas(0.0, HEIGHT)
    private var notes: TrackNotes? = null
    private var drawn: List<Any?>? = null
    private var clean = true

    /** Whether the code under the band is folded away, which the arrow tells. */
    var folded = false
        set(value) {
            field = value
            val points = if (value) arrayOf(0.0, 0.0, 8.0, 5.5, 0.0, 11.0) else arrayOf(0.0, 0.0, 11.0, 0.0, 5.5, 8.0)
            arrow.points.setAll(*points)
            header.tooltip = Tooltip(if (value) "Show the code of $name" else "Fold the code of $name away")
        }

    /** Whether the notes are drawn; without them the band is only as tall as its name. */
    var rolled = true
        set(value) {
            field = value
            listOf(still, moving, playing).forEach { it.isVisible = value }
            playing.isManaged = value
            minHeight = tall
            prefHeight = tall
            maxHeight = tall
            rollButton.accessibleText = if (value) "Hide the notes of $name" else "Show the notes of $name"
            rollButton.tooltip = Tooltip(rollButton.accessibleText)
            rollButton.opacity = if (value) 1.0 else 0.45
            requestLayout()
        }

    /** How tall the band is as it stands. */
    val tall: Double get() = if (rolled) HEIGHT else STRIP

    init {
        styleClass += "band"
        children.addAll(still, moving, header, rollButton)
        arrow.isVisible = toggle != null
        folded = false
        rolled = true
        // a press on a band is not one on the code it lies over
        addEventHandler(MouseEvent.ANY) { it.consume() }
    }

    override fun layoutChildren() {
        header.resizeRelocate(0.0, 0.0, LEFT, tall)
        rollButton.resizeRelocate(LEFT - ROLL - 4, 1.0, ROLL, STRIP - 2)
        for (canvas in listOf(still, moving)) {
            canvas.layoutX = LEFT
            canvas.width = (width - LEFT - RIGHT).coerceAtLeast(0.0)
        }
    }

    /** Shows [next] from now on. */
    fun show(next: TrackNotes) {
        notes = next
    }

    /**
     * Draws the band at [beat] of playing, or still while [beat] is negative, over [chords] by the bar;
     * a [muted] track is dim and lights nothing.
     */
    fun refresh(beat: Double, chords: List<String>, muted: Boolean, colours: ScoreColours) {
        val notes = notes ?: return
        opacity = if (muted) MUTED else 1.0
        if (still.width <= 0 || !rolled) return
        val pass = if (beat < 0) 0 else floor(beat / notes.loop).toInt()
        // pitches that change from bar to bar make another picture of each pass, and no others do
        val picture = listOf(notes, colours, still.width, if (notes.melody.any { it.pitches.size > 1 }) pass else 0)
        if (picture != drawn) {
            drawn = picture
            drawStill(notes, pass, colours)
        }
        playing.text = if (muted) "muted" else notes.sounding(beat, chords)
        if (beat < 0 && clean) return
        val g = moving.graphicsContext2D
        g.clearRect(0.0, 0.0, moving.width, HEIGHT)
        clean = beat < 0
        if (clean) return
        val now = beat - pass * notes.loop
        if (!muted) each(notes, pass) { drawn, y, height ->
            if (drawn.lights && drawn.sounds(now, notes.loop, beat)) bar(g, notes, drawn, y, height, colours.lit)
        }
        g.fill = colours.playhead
        g.fillRect((now / notes.loop * moving.width).coerceAtMost(moving.width - 2), 0.0, 2.0, HEIGHT)
    }

    private fun drawStill(notes: TrackNotes, pass: Int, colours: ScoreColours) {
        val g = still.graphicsContext2D
        val bars = Math.ceil(notes.loop / notes.beatsPerBar - BarChords.EPSILON).toInt()
        g.clearRect(0.0, 0.0, still.width, HEIGHT)
        for (bar in 0 until bars) {
            g.fill = if (bar % 2 == 0) colours.band else colours.bandOther
            val x = bar * notes.beatsPerBar / notes.loop * still.width
            g.fillRect(x, 0.0, notes.beatsPerBar / notes.loop * still.width, HEIGHT)
        }
        each(notes, pass) { drawn, y, height ->
            bar(g, notes, drawn, y, height, if (drawn.amp < STRONG) colours.soft else colours.note)
        }
    }

    // every hit and note with where it is: the drums above the melody, on a track that has both
    private fun each(notes: TrackNotes, pass: Int, draw: (Drawn, Double, Double) -> Unit) {
        val drums = if (notes.melody.isEmpty()) INSIDE else if (notes.drums.isEmpty()) 0.0 else INSIDE / 2
        val row = drums / notes.drums.size.coerceAtLeast(1)
        notes.drums.forEachIndexed { i, drum ->
            val height = (row - 2).coerceIn(2.0, 13.0)
            drum.hits.forEach { draw(it, MARGIN + i * row + (row - height) / 2, height) }
        }
        val pitch = (INSIDE - drums) / (notes.range.last - notes.range.first + 1)
        val height = (pitch - 0.5).coerceIn(3.0, 6.0)
        for (note in notes.melody) {
            val at = note.pitch(notes.bar(note.beat, pass)) ?: continue
            val up = notes.range.last - at
            draw(note, MARGIN + drums + up * pitch + (pitch - height) / 2, height)
        }
    }

    private fun bar(g: GraphicsContext, notes: TrackNotes, drawn: Drawn, y: Double, height: Double, colour: Color) {
        val scale = still.width / notes.loop
        g.fill = colour
        fun part(from: Double, to: Double) = g.fillRect(from * scale, y, ((to - from) * scale - 1).coerceAtLeast(1.5), height)
        val end = drawn.beat + drawn.length
        if (drawn.beat >= notes.loop) return
        part(drawn.beat, minOf(end, notes.loop))
        // what rings over the end of the loop is at the start of it too
        if (end > notes.loop + BarChords.EPSILON) part(0.0, minOf(end - notes.loop, drawn.beat))
    }

    companion object {
        /** How tall a band is, with the notes and without. */
        const val HEIGHT = 46.0
        const val STRIP = 22.0

        // the width of the button that hides the notes
        private const val ROLL = 19.0
        private const val MARGIN = 4.0
        private const val INSIDE = HEIGHT - 2 * MARGIN
        private const val MUTED = 0.5
        // below this a hit or a note is drawn soft, as the box draws a soft pad
        private const val STRONG = 0.45f
    }
}
