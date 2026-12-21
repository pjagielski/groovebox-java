package io.groovebox.studio

import javafx.application.Application

/**
 * Starts the studio. With JavaFX on the classpath rather than the module path, the Java launcher
 * refuses a main class that extends [Application] ("JavaFX runtime components are missing"), so
 * main lives here, as the box's does in `GrooveboxLauncher`.
 */
object StudioLauncher {
    /** Opens the studio on the script named in [args], or on the sample script. */
    @JvmStatic
    fun main(args: Array<String>) {
        Application.launch(Studio::class.java, *args)
    }
}
