package io.groovebox.studio

import javafx.application.Application
import javafx.application.Platform
import javafx.scene.control.Button
import javafx.scene.control.CheckMenuItem
import javafx.scene.control.Label
import javafx.scene.control.MenuBar
import javafx.scene.control.ToggleButton
import javafx.scene.SnapshotParameters
import javafx.scene.image.PixelFormat
import javafx.scene.image.WritableImage
import javafx.scene.paint.Color
import javafx.event.EventType
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.input.MouseButton
import javafx.scene.input.MouseEvent
import javafx.stage.PopupWindow
import javafx.stage.Window
import org.fxmisc.richtext.CodeArea
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Takes a picture of the studio playing a script, from the scene itself rather than the screen,
 * so it works on a locked or a busy desktop. It runs the studio on its fakes, which make no
 * sound, so neither does this; given `--silent`, on the real compiler and the fake engine.
 */
object StudioShot {
    /**
     * Writes the picture to the PNG named first in [args], of the script named after it, if any,
     * with the track `--track=<name>` gone to, `--fold=<name>` folded away, or `all`, the notes of
     * `--unroll=<name>` hidden, or of `all`, `--mute=<name>`
     * muted, the knob `--turn=<track>/<name>`, or `--turn=<name>` for one the script made, dragged up a little and still held, and the page `--page=<name>`
     * under the code, `--after=<ms>` of playing, in a window of `--size=<width>x<height>`. The code in
     * `--type=<code>` is typed at the end of the script, with Enter for each `\n`, and what the editor then offers is in the picture.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        val out = Path.of(args[0])
        fun option(name: String) = args.firstOrNull { it.startsWith(name) }?.removePrefix(name)
        val track = option(TRACK)
        val mute = option(MUTE)
        val fold = option(FOLD)
        val unroll = option(UNROLL)
        val turn = option(TURN)
        val page = option(PAGE)
        val type = option(TYPE)?.replace("\\n", "\n")
        val size = option(SIZE)?.split('x')?.map { it.toDouble() }
        val after = option(AFTER)?.toLong() ?: 2_200
        thread(isDaemon = true) {
            // the window shows when it is ready, later with a longer script; then the first
            // evaluation lands and the clock runs
            val shown = CompletableFuture<Unit>()
            while (!shown.isDone) {
                Thread.sleep(250)
                Platform.runLater { if (showing()) shown.complete(Unit) }
            }
            // and the script has run, which takes the real compiler a few seconds the first time
            val evaluated = CompletableFuture<Unit>()
            while (!evaluated.isDone) {
                Thread.sleep(250)
                Platform.runLater {
                    val status = studio().lookup("#studio-status") as Label
                    if (status.text != "Evaluating…") evaluated.complete(Unit)
                }
            }
            Thread.sleep(500)
            Platform.runLater {
                size?.let { (width, height) ->
                    studio().window.width = width
                    studio().window.height = height
                }
                (studio().lookup("#studio-play") as Button).fire()
                val root = studio().root
                track?.let { name -> root.lookupAll(".track-pad-name").map { it as Button }.first { it.text == name }.fire() }
                mute?.let { name ->
                    root.lookupAll(".track-pad-mute").map { it as ToggleButton }.first { it.accessibleText == "Mute $name" }.fire()
                }
                // all of them by the menu, as those out of sight have no band to press
                val view = (root.lookup(".menu-bar") as MenuBar).menus.first { it.text == "View" }.items
                if (fold == "all") view.first { it.text == "Fold all tracks" }.fire()
                if (unroll == "all") view.filterIsInstance<CheckMenuItem>().first { it.text == "Piano rolls" }.apply { isSelected = false }.fire()
                fold?.let { name -> root.lookupAll(".band-header").map { it as Button }.firstOrNull { it.accessibleText == name }?.fire() }
                page?.let { name -> root.lookupAll(".page-chip").map { it as ToggleButton }.first { it.text == name }.fire() }
            }
            unroll?.let { name ->
                // once the track gone to is in sight, and its band with it
                Thread.sleep(400)
                Platform.runLater { (studio().root.lookup("#studio-roll-$name") as Button?)?.fire() }
            }
            turn?.let {
                Thread.sleep(400)
                // of a track, or by the name the script gave it
                val called = if ('/' in it) it.split('/').let { (of, name) -> "$name of $of," } else "$it,"
                Platform.runLater {
                    val knob = studio().root.lookupAll(".knob").first { node -> node.accessibleText.startsWith(called) }
                    knob.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 0.0))
                    knob.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, -30.0))
                }
            }
            type?.let { code ->
                Thread.sleep(400)
                Platform.runLater {
                    val area = studio().root.lookup(".script") as CodeArea
                    area.requestFocus()
                    area.moveTo(area.length)
                    area.requestFollowCaret()
                }
                for (letter in code) {
                    Thread.sleep(60)
                    Platform.runLater { (studio().root.lookup(".script") as CodeArea).fireEvent(if (letter == '\n') ENTER else typed(letter)) }
                }
            }
            Thread.sleep(after)
            Platform.runLater {
                write(picture(), out)
                Platform.exit()
                exitProcess(0)
            }
        }
        val engine = if (Studio.SILENT in args) emptyArray() else arrayOf(Studio.FAKE)
        val studioArgs = args.drop(1).filterNot { arg -> OPTIONS.any(arg::startsWith) }
        Application.launch(Studio::class.java, *engine, *studioArgs.toTypedArray())
    }

    // the argument that picks the track on the screen, by its pad
    private const val TRACK = "--track="

    // the argument that says how long to play before the picture, to catch a bar further on
    private const val AFTER = "--after="

    // the arguments that mute a track, turn to a page and size the window
    private const val MUTE = "--mute="
    private const val PAGE = "--page="
    private const val FOLD = "--fold="
    private const val UNROLL = "--unroll="
    private const val TURN = "--turn="
    private const val SIZE = "--size="
    private const val TYPE = "--type="
    private val OPTIONS = listOf(TRACK, AFTER, MUTE, PAGE, SIZE, FOLD, UNROLL, TURN, TYPE)

    private fun mouse(type: EventType<MouseEvent>, y: Double) = MouseEvent(type, 0.0, y, 0.0, y, MouseButton.PRIMARY, 1,
        false, false, false, false, true, false, false, true, false, false, null)

    private fun typed(letter: Char) = KeyEvent(KeyEvent.KEY_TYPED, letter.toString(), "", KeyCode.UNDEFINED, false, false, false, false)

    // Enter is a key pressed, and no letter
    private val ENTER get() = KeyEvent(KeyEvent.KEY_PRESSED, "\r", "Enter", KeyCode.ENTER, false, false, false, false)

    // the studio with the lists and the hints over it, which are windows of their own
    private fun picture(): WritableImage {
        val scene = studio()
        val whole = scene.root.snapshot(null, null)
        val clear = SnapshotParameters().apply { fill = Color.TRANSPARENT }
        for (popup in Window.getWindows().filterIsInstance<PopupWindow>().filter { it.isShowing }) {
            val at = scene.root.screenToLocal(popup.x + popup.scene.x, popup.y + popup.scene.y)
            val over = popup.scene.root.snapshot(clear, null)
            for (y in 0 until over.height.toInt()) for (x in 0 until over.width.toInt()) {
                val colour = over.pixelReader.getColor(x, y)
                val (toX, toY) = at.x.toInt() + x to at.y.toInt() + y
                if (colour.opacity > 0.5 && toX in 0 until whole.width.toInt() && toY in 0 until whole.height.toInt()) whole.pixelWriter.setColor(toX, toY, colour)
            }
        }
        return whole
    }

    // the studio's own window: a tooltip or a popup shown by then is a window too
    private fun showing() = Window.getWindows().any { it.scene?.lookup("#studio-play") != null }

    private fun studio() = Window.getWindows().first { it.scene?.lookup("#studio-play") != null }.scene

    private fun write(image: javafx.scene.image.Image, out: Path) {
        val width = image.width.toInt()
        val height = image.height.toInt()
        val pixels = IntArray(width * height)
        image.pixelReader.getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width)
        val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        picture.setRGB(0, 0, width, height, pixels, 0, width)
        Files.createDirectories(out.toAbsolutePath().parent)
        ImageIO.write(picture, "png", out.toFile())
    }
}
