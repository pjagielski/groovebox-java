package io.groovebox.studio

import javafx.application.Application
import javafx.application.Platform
import javafx.scene.control.Button
import javafx.scene.image.PixelFormat
import javafx.stage.Window
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Takes a picture of the studio playing a script, from the scene itself rather than the screen,
 * so it works on a locked or a busy desktop. It runs the studio on its fakes, which make no
 * sound, so neither does this.
 */
object StudioShot {
    /** Writes the picture to the PNG named first in [args], of the script named second, if any. */
    @JvmStatic
    fun main(args: Array<String>) {
        val out = Path.of(args[0])
        thread(isDaemon = true) {
            // long enough for the window to show, the first evaluation to land and the clock to run
            Thread.sleep(2_500)
            Platform.runLater {
                val scene = Window.getWindows().first().scene
                (scene.lookup("#studio-play") as Button).fire()
            }
            Thread.sleep(2_200)
            Platform.runLater {
                write(Window.getWindows().first().scene.root.snapshot(null, null), out)
                Platform.exit()
                exitProcess(0)
            }
        }
        Application.launch(Studio::class.java, Studio.FAKE, *args.drop(1).toTypedArray())
    }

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
