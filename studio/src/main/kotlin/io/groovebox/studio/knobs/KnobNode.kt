package io.groovebox.studio.knobs

import io.groovebox.studio.score.ScoreColours
import io.groovebox.ui.Look
import javafx.geometry.Pos
import javafx.scene.AccessibleRole
import javafx.scene.canvas.Canvas
import javafx.scene.control.Label
import javafx.scene.control.Tooltip
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.input.MouseButton
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.shape.ArcType
import javafx.scene.shape.StrokeLineCap
import kotlin.math.cos
import kotlin.math.sin

/**
 * A knob to a number of the script, turned as the box's knobs are: dragged up or down, slowly with
 * Shift held, or by the arrow keys. The wheel is left to the code it stands beside, which would
 * otherwise stop scrolling, and change, wherever the mouse came over a knob.
 *
 * [turned] is given the number as the script is to have it, and [released] is called when the hand
 * lets go of it.
 */
class KnobNode(private val turned: (String) -> Unit, private val released: () -> Unit) : VBox(1.0) {
    private val label = Label().apply { styleClass += "knob-name" }
    private val dial = Canvas(DIAL, DIAL)
    private val readout = Label().apply { styleClass += "knob-value" }
    private var range: KnobRange? = null
    private var colours = ScoreColours.SCREEN
    // where the hand has it, which a number with few decimals is too coarse to tell
    private var position = 0.0
    private var value = 0.0
    private var held = false
    private var dragFrom = 0.0

    /** Whether the knob is being used or about to be, and its number in the script should show. */
    val pointedAt: Boolean get() = held || isHover || isFocused

    init {
        styleClass += "knob"
        alignment = Pos.TOP_CENTER
        isFocusTraversable = true
        accessibleRole = AccessibleRole.SLIDER
        children.addAll(label, dial, readout)
        setOnMousePressed { event ->
            requestFocus()
            if (event.button == MouseButton.PRIMARY) {
                held = true
                dragFrom = event.sceneY
            }
            event.consume()
        }
        setOnMouseDragged { event ->
            if (held) turn((dragFrom - event.sceneY) / FULL_TURN / if (event.isShiftDown) SLOWER else 1.0)
            dragFrom = event.sceneY
            event.consume()
        }
        setOnMouseReleased { event ->
            if (held) released()
            held = false
            event.consume()
        }
        setOnMouseClicked { it.consume() }
        addEventHandler(KeyEvent.KEY_PRESSED) { event ->
            val up = when (event.code) {
                KeyCode.UP, KeyCode.RIGHT -> 1
                KeyCode.DOWN, KeyCode.LEFT -> -1
                else -> return@addEventHandler
            }
            val steps = range?.takeIf { it.steps }
            val by = if (steps != null) 1 / (steps.max - steps.min) else if (event.isShiftDown) 0.002 else 0.02
            // a step of the keys is a whole one from where the number is, wherever the hand left it
            if (steps != null) position = steps.position(value)
            move(up * by)
            released()
            event.consume()
        }
        focusedProperty().addListener { _ -> draw() }
        Tooltip.install(this, Tooltip("Drag up or down to change the number in the script, with Shift slowly"))
    }

    /** Shows [knob] as the script has it; while it is held, the hand knows better where it is. */
    fun show(knob: ScriptKnob, next: ScoreColours) {
        val at = knob.value.toDouble()
        if (range == knob.range && value == at && colours === next) return
        if (!held) position = knob.range.position(at)
        range = knob.range
        value = at
        colours = next
        label.text = knob.range.label
        readout.text = knob.range.read(at)
        accessibleText = "${knob.range.label} of ${knob.track}, ${readout.text}"
        draw()
    }

    private fun turn(by: Double) {
        val range = range ?: return
        // a step to so many pixels, however few steps there are
        move(if (range.steps) by * FULL_TURN / PIXELS_A_STEP / (range.max - range.min) else by)
    }

    private fun move(by: Double) {
        position = (position + by).coerceIn(0.0, 1.0)
        range?.let { turned(it.written(position)) }
    }

    private fun draw() {
        val range = range ?: return
        val g = dial.graphicsContext2D
        val at = range.position(value)
        val middle = DIAL / 2
        g.clearRect(0.0, 0.0, DIAL, DIAL)
        g.lineCap = StrokeLineCap.ROUND
        g.lineWidth = 5.0
        g.stroke = colours.track
        g.strokeArc(INSET, INSET, DIAL - 2 * INSET, DIAL - 2 * INSET, START, -SWEEP, ArcType.OPEN)
        g.stroke = ARC
        // from nothing, which for a range below zero too is not its lower end
        val from = range.centre?.let(range::position) ?: if (range.min < 0) range.position(0.0) else 0.0
        if (at != from || range.centre == null) g.strokeArc(INSET, INSET, DIAL - 2 * INSET, DIAL - 2 * INSET, START - SWEEP * from, -SWEEP * (at - from), ArcType.OPEN)
        g.fill = colours.dial
        g.fillOval(middle - FACE, middle - FACE, 2 * FACE, 2 * FACE)
        if (isFocused) {
            g.stroke = colours.lit
            g.lineWidth = 2.0
            g.strokeOval(middle - FACE, middle - FACE, 2 * FACE, 2 * FACE)
        }
        val angle = Math.toRadians(START - SWEEP * at)
        g.stroke = colours.pointer
        g.lineWidth = 2.5
        g.strokeLine(middle + cos(angle) * 5, middle - sin(angle) * 5, middle + cos(angle) * 10, middle - sin(angle) * 10)
    }

    companion object {
        /** The room a knob takes, its name and its number with it. */
        const val WIDTH = 88.0
        const val HEIGHT = 84.0
        private const val DIAL = 46.0
        private const val INSET = 4.0
        private const val FACE = 13.5
        private const val START = 225.0
        private const val SWEEP = 270.0
        private const val FULL_TURN = 180.0
        private const val PIXELS_A_STEP = 28.0
        private const val SLOWER = 5.0
        private val ARC = Color.web(Look.PLAY)
    }
}
