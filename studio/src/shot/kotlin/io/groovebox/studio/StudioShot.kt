package io.groovebox.studio

import javafx.application.Application
import javafx.application.Platform
import javafx.scene.control.Button
import javafx.scene.control.CheckMenuItem
import javafx.scene.control.Label
import javafx.scene.control.MenuBar
import javafx.scene.control.ToggleButton
import javafx.scene.image.PixelFormat
import javafx.event.EventType
import javafx.scene.input.MouseButton
import javafx.scene.input.MouseEvent
import javafx.stage.Window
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
     * muted, the knob `--turn=<track>/<name>` dragged up a little and still held, and the page `--page=<name>`
     * under the code, `--after=<ms>` of playing, in a window of `--size=<width>x<height>`.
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
                val (of, name) = it.split('/')
                Platform.runLater {
                    val knob = studio().root.lookupAll(".knob").first { node -> node.accessibleText.startsWith("$name of $of,") }
                    knob.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 0.0))
                    knob.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, -30.0))
                }
            }
            Thread.sleep(after)
            Platform.runLater {
                write(studio().root.snapshot(null, null), out)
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
    private val OPTIONS = listOf(TRACK, AFTER, MUTE, PAGE, SIZE, FOLD, UNROLL, TURN)

    private fun mouse(type: EventType<MouseEvent>, y: Double) = MouseEvent(type, 0.0, y, 0.0, y, MouseButton.PRIMARY, 1,
        false, false, false, false, true, false, false, true, false, false, null)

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
