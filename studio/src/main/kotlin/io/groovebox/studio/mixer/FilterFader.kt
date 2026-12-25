package io.groovebox.studio.mixer

import io.groovebox.ui.Look
import javafx.scene.AccessibleRole
import javafx.scene.canvas.Canvas
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.input.MouseButton
import javafx.scene.layout.Region
import javafx.scene.paint.Color

/**
 * The strip along the bottom of the filter's pad, lit from its middle to the handle by as much as
 * the filter takes away. The hand drags it from anywhere, slowly with Shift held, as it does a
 * [PadFader]; a double click or Escape turns the filter off. [turned] is given each position, and
 * [released] is called when the hand lets go. A filter the script works out only shows where it is.
 */
class FilterFader(private val turned: (Double) -> Unit, private val released: () -> Unit) : Region() {
    private val canvas = Canvas()
    // where the hand has it, which the middle catches only what is heard of
    private var hand = FilterScale.OFF
    private var position = FilterScale.OFF
    private var held = false
    private var dragFrom = 0.0
    private var painted: List<Any>? = null
    private var settable = true

    /** Whether the fader is in use or under the mouse, and its number in the script should show. */
    val pointedAt: Boolean get() = held || isHover || isFocused

    init {
        children += canvas
        styleClass += "track-pad-fader"
        accessibleRole = AccessibleRole.SLIDER
        isFocusTraversable = true
        minWidth = 0.0
        minHeight = PadFader.HEIGHT
        prefHeight = PadFader.HEIGHT
        maxHeight = PadFader.HEIGHT
        setOnMousePressed { event ->
            if (event.button == MouseButton.PRIMARY) {
                requestFocus()
                held = true
                hand = position
                dragFrom = event.sceneX
                if (event.clickCount == 2) moveTo(FilterScale.OFF)
            }
            event.consume()
        }
        setOnMouseDragged { event ->
            if (held) moveTo(hand + (event.sceneX - dragFrom) / span() / if (event.isShiftDown) SLOWER else 1.0)
            dragFrom = event.sceneX
            event.consume()
        }
        setOnMouseReleased { event ->
            if (held) released()
            held = false
            event.consume()
        }
        addEventHandler(KeyEvent.KEY_PRESSED) { event ->
            val step = if (event.isShiftDown) STEP / SLOWER else STEP
            when (event.code) {
                KeyCode.UP, KeyCode.RIGHT -> moveTo(hand + step)
                KeyCode.DOWN, KeyCode.LEFT -> moveTo(hand - step)
                KeyCode.ESCAPE -> moveTo(FilterScale.OFF)
                else -> return@addEventHandler
            }
            released()
            event.consume()
        }
    }

    /** Shows the filter at [now]; while it is held, the hand knows better where it is than the script's number. */
    fun show(now: Double, settable: Boolean) {
        this.settable = settable
        if (now != position) {
            position = now
            if (!held) hand = now
        }
        paint()
    }

    private fun moveTo(next: Double) {
        if (!settable) return
        hand = next.coerceIn(0.0, 1.0)
        position = FilterScale.caught(hand)
        turned(position)
        paint()
    }

    override fun layoutChildren() {
        if (canvas.width == width && canvas.height == height) return
        canvas.width = width
        canvas.height = height
        painted = null
        paint()
    }

    private fun span() = maxOf(1.0, width - HANDLE)

    private fun paint() {
        val now = listOf(position, isFocused, settable)
        if (now == painted) return
        painted = now
        val g = canvas.graphicsContext2D
        val middle = height / 2
        fun x(at: Double) = HANDLE / 2 + at * span()
        g.clearRect(0.0, 0.0, width, height)
        g.fill = Look.CELL_NOW
        g.fillRoundRect(x(0.0), middle - BAR / 2, span(), BAR, BAR, BAR)
        g.fillRect(x(FilterScale.OFF) - 0.5, middle + BAR / 2 + 1, 1.0, 3.0)
        g.fill = ON
        g.fillRect(x(minOf(position, FilterScale.OFF)), middle - BAR / 2, x(maxOf(position, FilterScale.OFF)) - x(minOf(position, FilterScale.OFF)), BAR)
        val at = Math.round(x(position)).toDouble()
        g.fill = if (isFocused) FOCUS else if (position == FilterScale.OFF || !settable) Look.SCREEN_DIM else Look.SCREEN_TEXT
        g.fillRoundRect(at - HANDLE / 2, 0.0, HANDLE, height, 6.0, 6.0)
    }

    private companion object {
        const val HANDLE = 9.0
        const val BAR = 5.0
        const val SLOWER = 5.0
        const val STEP = 0.025
        val ON = Color.web(Look.PAD_STRONG)
        val FOCUS = Color.web(Look.PAD_HELD)
    }
}
