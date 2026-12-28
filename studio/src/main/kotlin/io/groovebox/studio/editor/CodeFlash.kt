package io.groovebox.studio.editor

import io.groovebox.live.source.Place
import io.groovebox.studio.score.BarRuler
import io.groovebox.studio.score.ScoreColours
import io.groovebox.studio.script.TextTrail
import javafx.animation.FadeTransition
import javafx.animation.Interpolator
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.paint.CycleMethod
import javafx.scene.paint.LinearGradient
import javafx.scene.paint.Stop
import javafx.scene.shape.Rectangle
import javafx.util.Duration

/** Rows of the editor to light, from [y] and so high; from the edge of the window if of a [band]. */
data class Lit(val y: Double, val height: Double, val band: Boolean = false)

/**
 * The light that goes over the new lines of a script the moment they are heard: on at once, as a pad
 * is when hit, and out in under a second. It lies over the code rather than in its styles, so that it
 * fades without a word being laid out again.
 */
class CodeFlash {
    /** The light, to lay over the code; the mouse goes through it. */
    val node: Pane = Pane().apply {
        styleClass += "code-flash"
        isMouseTransparent = true
        opacity = 0.0
        // a line scrolled half away is not lit over what is above the code
        clip = Rectangle().also {
            it.widthProperty().bind(widthProperty())
            it.heightProperty().bind(heightProperty())
        }
    }

    private val fade = FadeTransition(Duration.millis(FADE_MILLIS), node).apply {
        toValue = 0.0
        // it stays bright for a moment, and is not cut off at the end
        interpolator = Interpolator.SPLINE(0.35, 0.0, 0.6, 1.0)
        setOnFinished { end() }
    }
    private var paint = paint(Color.TRANSPARENT)

    /** The places being lit, and the trail that tells where they are now; none once the light is out. */
    var places: List<Place> = emptyList()
        private set
    var trail: TextTrail? = null
        private set

    /** Lights [next], places that [trail] follows, in [colours]. */
    fun start(next: List<Place>, trail: TextTrail, colours: ScoreColours) {
        fade.stop()
        places = next
        this.trail = trail
        paint = paint(colours.flash)
        node.blendMode = colours.flashed
        node.children.clear()
        // a whole script is a whole screen of light, on a stage that may be dark
        fade.fromValue = if (next.size > MANY) SOFT else BRIGHT
        node.opacity = fade.fromValue
        fade.playFromStart()
    }

    private fun end() {
        places = emptyList()
        trail = null
        node.children.clear()
    }

    /** Puts the light on [rows], as wide as the code. */
    fun place(rows: List<Lit>) {
        val rectangles = node.children
        while (rectangles.size > rows.size) rectangles.removeLast()
        while (rectangles.size < rows.size) rectangles += Rectangle()
        rows.zip(rectangles) { row, node ->
            val rectangle = node as Rectangle
            rectangle.x = if (row.band) 0.0 else BarRuler.LEFT - BEFORE
            rectangle.y = row.y
            rectangle.width = (this.node.width - rectangle.x).coerceAtLeast(0.0)
            rectangle.height = row.height
            rectangle.fill = paint
        }
    }

    companion object {
        private const val FADE_MILLIS = 900.0
        private const val BRIGHT = 0.5
        private const val SOFT = 0.3
        private const val MANY = 12
        // the light begins a little before the code
        private const val BEFORE = 5.0

        // brightest where the code begins, and weaker towards the knobs
        private fun paint(colour: Color) = LinearGradient(0.0, 0.0, 1.0, 0.0, true, CycleMethod.NO_CYCLE,
            Stop(0.0, colour), Stop(0.35, colour), Stop(1.0, colour.deriveColor(0.0, 1.0, 1.0, 0.15)))

        /** [rows] from the top down, those that touch as one, so that no seam shows between two lines. */
        fun joined(rows: List<Lit>): List<Lit> {
            val joined = mutableListOf<Lit>()
            for (row in rows.sortedBy { it.y }) {
                val last = joined.lastOrNull()
                if (last != null && last.band == row.band && row.y - (last.y + last.height) < 1.5) {
                    joined[joined.lastIndex] = last.copy(height = maxOf(last.height, row.y + row.height - last.y))
                } else joined += row
            }
            return joined
        }
    }
}
