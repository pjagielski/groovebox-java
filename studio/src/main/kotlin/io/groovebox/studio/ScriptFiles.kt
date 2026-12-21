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

    /** The sample script the studio opens on, from its resources. */
    fun sample(): String {
        val stream = ScriptFiles::class.java.getResourceAsStream(SAMPLE_NAME)
            ?: error("the sample script $SAMPLE_NAME is missing from the studio's resources")
        return stream.use { lf(it.readAllBytes().decodeToString()) }
    }

    private fun lf(text: String) = text.replace("\r\n", "\n").replace('\r', '\n')
}
