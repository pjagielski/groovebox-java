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
 * The strip along the bottom of a pad: how loud its track is as it plays, and over it on the same
 * scale the handle of its gain. The handle is dragged along, slowly with Shift held, or moved by the
 * arrow keys; the hand can take the strip anywhere, as a gain that jumped to the mouse would be heard.
 *
 * [turned] is given the gain as the script is to have it, and [released] is called when the hand lets
 * go. The master's strip is a meter alone, and has neither.
 */
class PadFader(private val turned: ((String) -> Unit)?, private val released: () -> Unit = {}) : Region() {
    private val canvas = Canvas()
    // where the hand has it, which a number of two places is too coarse to tell
    private var position = 0.0
    private var held = false
    private var dragFrom = 0.0
    private var level = 0.0
    private var muted = false
    private var settable = false
    // what is painted, to paint again only when that changes
    private var painted: List<Any>? = null

    /** Whether the hand is on it or about to be, and its number in the script should show. */
    val pointedAt: Boolean get() = settable && (held || isHover || isFocused)

    init {
        children += canvas
        minWidth = 0.0
        minHeight = HEIGHT
        prefHeight = HEIGHT
        maxHeight = HEIGHT
        if (turned != null) handle()
    }

    private fun handle() {
        styleClass += "track-pad-fader"
        accessibleRole = AccessibleRole.SLIDER
        setOnMousePressed { event ->
            if (settable && event.button == MouseButton.PRIMARY) {
                requestFocus()
                held = true
                dragFrom = event.sceneX
            }
            event.consume()
        }
        setOnMouseDragged { event ->
            if (held) move((event.sceneX - dragFrom) / span() / if (event.isShiftDown) SLOWER else 1.0)
            dragFrom = event.sceneX
            event.consume()
        }
        setOnMouseReleased { event ->
            if (held) released()
            held = false
            event.consume()
        }
        addEventHandler(KeyEvent.KEY_PRESSED) { event ->
            val up = when (event.code) {
                KeyCode.UP, KeyCode.RIGHT -> 1
                KeyCode.DOWN, KeyCode.LEFT -> -1
                else -> return@addEventHandler
            }
            if (settable) {
                // a decibel, or with Shift a quarter of one
                move(up * (if (event.isShiftDown) 0.25 else 1.0) / (LevelScale.TOP - LevelScale.FLOOR))
                released()
            }
            event.consume()
        }
    }

    /** Shows the track's [gain], unless the hand has it, and whether the script lets it be [settable]. */
    fun show(gain: Double, muted: Boolean, settable: Boolean) {
        if (!held && LevelScale.written(position).toDouble() != gain) position = LevelScale.position(gain)
        this.muted = muted
        this.settable = settable
        // without a number of its own in the script there is nothing to take hold of
        isFocusTraversable = settable
    }

    /** Shows [peak], the loudest of the latest block, going up at once and falling slowly, and paints. */
    fun refresh(peak: Double) {
        level = maxOf(LevelScale.position(peak), level - FALL)
        paint()
    }

    override fun layoutChildren() {
        if (canvas.width == width && canvas.height == height) return
        canvas.width = width
        canvas.height = height
        painted = null
        paint()
    }

    private fun move(by: Double) {
        position = (position + by).coerceIn(0.0, 1.0)
        turned?.invoke(LevelScale.written(position))
    }

    private fun span() = maxOf(1.0, width - HANDLE)

    private fun paint() {
        val now = listOf(level, position, muted, settable, isFocused)
        if (now == painted) return
        painted = now
        val g = canvas.graphicsContext2D
        val middle = height / 2
        fun x(at: Double) = HANDLE / 2 + at * span()
        fun bar(from: Double, to: Double, colour: Color) {
            g.fill = colour
            g.fillRoundRect(x(from), middle - BAR / 2, x(to) - x(from), BAR, BAR, BAR)
        }
        g.clearRect(0.0, 0.0, width, height)
        val master = turned == null
        bar(0.0, 1.0, if (master) Look.CELL_NOW else if (muted) EMPTY else GROOVE)
        if (level > 0) bar(0.0, level, if (master) Look.CELL_ON else if (muted) Look.QUIET_INK else INK)
        // over unity it is too loud for the master as it is
        if (level > LevelScale.UNITY) bar(LevelScale.UNITY, level, if (master) LOUD_ON_SCREEN else LOUD)
        if (master) return
        g.fill = if (muted) Look.QUIET_INK else INK
        g.fillRect(x(LevelScale.UNITY) - 0.5, middle + BAR / 2 + 1, 1.0, 3.0)
        // a gain that is worked out is told, but by a mark and not by a handle
        val at = Math.round(x(position)).toDouble()
        if (!settable) return g.fillRect(at - 1, 1.0, 2.0, height - 2)
        g.fillRoundRect(at - HANDLE / 2, 0.0, HANDLE, height, 6.0, 6.0)
        g.fill = if (isFocused) FOCUS else if (muted) Look.CHIP_OFF.let(Color::web) else Color.WHITE
        g.fillRoundRect(at - HANDLE / 2 + 1, 1.0, HANDLE - 2, height - 2, 4.0, 4.0)
    }

    companion object {
        /** How tall the strip is. */
        const val HEIGHT = 15.0
        private const val HANDLE = 9.0
        private const val BAR = 5.0
        private const val SLOWER = 5.0
        // how far the meter falls in a frame, 0.8 dB
        private const val FALL = 0.8 / (LevelScale.TOP - LevelScale.FLOOR)
        private val INK = Color.web(Look.PAD_TEXT)
        private val GROOVE = Color.web(Look.PAD_TEXT, 0.2)
        private val EMPTY = Color.web("#dcd7ca")
        private val LOUD = Color.web("#b3401a")
        private val LOUD_ON_SCREEN = Color.web(Look.PAD_STRONG)
        private val FOCUS = Color.web(Look.PAD_HELD)
    }
}
