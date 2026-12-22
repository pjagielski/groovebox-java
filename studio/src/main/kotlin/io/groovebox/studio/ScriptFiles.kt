package io.groovebox.studio

import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads and writes scripts as UTF-8 with LF line endings, whatever the system, so a script saved
 * on Windows reads the same everywhere and its line numbers are the compiler's.
 */
object ScriptFiles {
    /** The name the sample script is shown under until it is saved somewhere. */
    const val SAMPLE_NAME = "sample.live.kts"

    /** The text of the script at [path], with its line endings made LF. */
    fun read(path: Path): String = lf(Files.readString(path))

    /** Writes [text] to [path] with LF line endings. */
    fun write(path: Path, text: String) {
        Files.writeString(path, lf(text))
    }

    /**
     * The example scripts in the studio's resources, by file name, with what the Examples menu
     * calls each: the sample the studio opens on, and the box's demos written as scripts.
     */
    val EXAMPLES: Map<String, String> = linkedMapOf(
        SAMPLE_NAME to "A first jam",
        "disco.live.kts" to "Disco in A minor (the box's demo)",
        "disco-kotlin.live.kts" to "The same disco in plain Kotlin",
    )

    /** The sample script the studio opens on, from its resources. */
    fun sample(): String = example(SAMPLE_NAME)

    /** The text of the example script [name], one of [EXAMPLES], from the studio's resources. */
    fun example(name: String): String {
        val stream = ScriptFiles::class.java.getResourceAsStream(name)
            ?: error("the example script $name is missing from the studio's resources")
        return stream.use { lf(it.readAllBytes().decodeToString()) }
    }

    private fun lf(text: String) = text.replace("\r\n", "\n").replace('\r', '\n')
}
