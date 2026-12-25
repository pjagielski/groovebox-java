package io.groovebox.studio

import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads and writes scripts as UTF-8 with LF line endings, whatever the system, so a script saved
 * on Windows reads the same everywhere and its line numbers are the compiler's.
 */
object ScriptFiles {
    /** The example the studio opens on, and the name it is shown under until it is saved somewhere. */
    const val START_NAME = "disco-kotlin.live.kts"

    /** The text of the script at [path], with its line endings made LF. */
    fun read(path: Path): String = lf(Files.readString(path))

    /** Writes [text] to [path] with LF line endings. */
    fun write(path: Path, text: String) {
        Files.writeString(path, lf(text))
    }

    /** The folder of the script at [path], to look for others in; null if there is none, or it is gone since. */
    fun folder(path: Path?): Path? = path?.toAbsolutePath()?.parent?.takeIf(Files::isDirectory)

    /**
     * The example scripts in the studio's resources, by file name, with what the Examples menu
     * calls each: the box's demo written as a script, which the studio opens on, and others.
     */
    val EXAMPLES: Map<String, String> = linkedMapOf(
        START_NAME to "Disco in A minor (the box's demo)",
        "disco.live.kts" to "The same disco in patterns",
        "sample.live.kts" to "A small jam of two bars",
    )

    /** The script the studio opens on, from its resources. */
    fun start(): String = example(START_NAME)

    /** The text of the example script [name], one of [EXAMPLES], from the studio's resources. */
    fun example(name: String): String {
        val stream = ScriptFiles::class.java.getResourceAsStream(name)
            ?: error("the example script $name is missing from the studio's resources")
        return stream.use { lf(it.readAllBytes().decodeToString()) }
    }

    private fun lf(text: String) = text.replace("\r\n", "\n").replace('\r', '\n')
}
