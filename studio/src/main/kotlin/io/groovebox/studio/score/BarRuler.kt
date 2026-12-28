package io.groovebox.studio.score

import io.groovebox.ui.Look
import javafx.geometry.VPos
import javafx.scene.canvas.Canvas
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.text.Font
import javafx.scene.text.FontWeight

/** The bars of the loop in a row over the script, each with its number and its chord, the one that sounds lit. */
class BarRuler {
    private val canvas = Canvas(0.0, HEIGHT)
    private var drawn: List<Any>? = null

    /** The ruler; it takes the width it is given. */
    val node: Pane = object : Pane(canvas) {
        override fun layoutChildren() {
            canvas.width = width
        }
    }.apply {
        id = "studio-bars"
        minHeight = HEIGHT
        prefHeight = HEIGHT
        maxHeight = HEIGHT
    }

    /** Shows a bar for each of [chords], its chord or nothing, with bar [lit] lit, or none if it is negative. */
    fun show(chords: List<String>, lit: Int, colours: ScoreColours) {
        // asked on every frame, and drawn only when there is something new to see
        val now = listOf(chords, lit, colours, canvas.width)
        if (now == drawn) return
        drawn = now
        val g = canvas.graphicsContext2D
        g.fill = colours.ruler
        g.fillRect(0.0, 0.0, canvas.width, HEIGHT)
        g.textBaseline = VPos.CENTER
        val cell = (canvas.width - LEFT - RIGHT) / chords.size
        // a long loop numbers every other bar, or every fourth, as they fit, and leaves the chords out
        val every = generateSequence(1) { it * 2 }.first { cell * it >= NUMBER_WIDTH || it > chords.size }
        chords.forEachIndexed { bar, chord ->
            val x = LEFT + bar * cell
            val here = bar == lit
            if (here) {
                g.fill = colours.bar
                g.fillRoundRect(x, 4.0, cell - 3, HEIGHT - 8, 6.0, 6.0)
            }
            // of a crowd of bars the lit one is a mark, whose number the clock tells
            if (bar % every != 0) return@forEachIndexed
            g.fill = if (!here) colours.text else if (colours === ScoreColours.PAPER) Look.INK else HIT
            g.font = if (here) BOLD else PLAIN
            val number = (bar + 1).toString()
            g.fillText(if (cell >= CHORD_WIDTH && chord.isNotEmpty()) "$number  $chord" else number, x + 6, HEIGHT / 2, cell * every - 8)
        }
    }

    companion object {
        /** How tall the ruler is. */
        const val HEIGHT = 30.0

        /**
         * Where the loop begins in the score and how far from its right edge it ends. The code begins
         * there too, after the line numbers, so the first note of a band is over the first letter.
         */
        const val LEFT = 124.0
        const val RIGHT = 16.0
        private const val NUMBER_WIDTH = 26.0
        private const val CHORD_WIDTH = 64.0
        private val HIT = Color.web(Look.PAD_HIT)
        private val PLAIN = Font.font("Segoe UI", 13.0)
        private val BOLD = Font.font("Segoe UI", FontWeight.BOLD, 13.0)
    }
}
