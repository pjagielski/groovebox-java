package io.groovebox.studio.script

import java.nio.file.Path

/**
 * The script that is open: the file it is kept in, or the example it came from while it has none, and
 * whether the text differs from what was last read or written. The text itself is the editor's, so it
 * is handed in where it is asked about.
 */
class ScriptDocument {
    /** Where the script is saved, or null while it is nowhere yet. */
    var file: Path? = null
        private set

    // what an unsaved script is called and saved as by default: the example it came from
    private var untitled = ScriptFiles.START_NAME
    private var saved = ""

    /** The name of the script's file, or the one it would be saved under. */
    val name: String get() = file?.fileName?.toString() ?: untitled

    /** The folder to look for other scripts in, or null if the script has none that is still there. */
    val folder: Path? get() = ScriptFiles.folder(file)

    /** Opens the script at [path] and gives its text. One that cannot be read leaves the last one open. */
    fun open(path: Path): String {
        val text = ScriptFiles.read(path)
        file = path
        saved = text
        return text
    }

    /** Opens the example [name] as a new script, under its own name, so that saving it asks where to. */
    fun example(name: String): String {
        val text = ScriptFiles.example(name)
        file = null
        untitled = name
        saved = text
        return text
    }

    /** Writes [text] to [path], which is the script's file from then on. */
    fun save(text: String, path: Path) {
        ScriptFiles.write(path, text)
        file = path
        saved = text
    }

    /** Whether [text], as the editor has it now, would be lost if the script were let go of. */
    fun modified(text: String): Boolean = text != saved

    /** The window's title over [text], with a dot before the name of a script that is not saved. */
    fun title(text: String): String = (if (modified(text)) "• " else "") + name + " — Groovebox Studio"

    /** What the header calls the script with [text] in it: its name, and whether it is saved. */
    fun label(text: String): String = name + if (file == null) " (not saved)" else if (modified(text)) " (modified)" else ""
}
