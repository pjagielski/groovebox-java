package io.groovebox.studio

import javafx.application.Application
import javafx.application.Platform
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.ToggleButton
import javafx.scene.image.PixelFormat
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
     * with the track `--track=<name>` on the screen, `--after=<ms>` of playing.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        val out = Path.of(args[0])
        val track = args.firstOrNull { it.startsWith(TRACK) }?.removePrefix(TRACK)
        val after = args.firstOrNull { it.startsWith(AFTER) }?.removePrefix(AFTER)?.toLong() ?: 2_200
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
                (studio().lookup("#studio-play") as Button).fire()
                track?.let { name ->
                    studio().root.lookupAll(".track-chip").map { it as ToggleButton }.firstOrNull { it.text == name }?.fire()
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
        val studioArgs = args.drop(1).filterNot { it.startsWith(TRACK) || it.startsWith(AFTER) }
        Application.launch(Studio::class.java, *engine, *studioArgs.toTypedArray())
    }

    // the argument that picks the track on the screen, by its chip
    private const val TRACK = "--track="

    // the argument that says how long to play before the picture, to catch a bar further on
    private const val AFTER = "--after="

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
