package io.groovebox.studio

import javafx.application.Application
import kotlin.system.exitProcess

/**
 * Starts the studio. With JavaFX on the classpath rather than the module path, the Java launcher
 * refuses a main class that extends [Application] ("JavaFX runtime components are missing"), so
 * main lives here, as the box's does in `GrooveboxLauncher`.
 */
object StudioLauncher {
    /**
     * Opens the studio on the script named in [args], or on the sample script. With `--check` it opens
     * nothing: it says what [StudioCheck] found, and ends with 1 if that was a fault.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        if ("--check" in args) {
            val faults = StudioCheck.examples()
            println(if (faults.isEmpty()) "The studio's examples all run" else faults.joinToString("\n"))
            exitProcess(if (faults.isEmpty()) 0 else 1)
        }
        Application.launch(Studio::class.java, *args)
    }
}
