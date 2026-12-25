package io.groovebox.studio.script

import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ScriptFilesTest {
    @Test
    fun aScriptIsWrittenAndReadWithLfEndings(@TempDir dir: Path) {
        val file = dir.resolve("jam.live.kts")
        ScriptFiles.write(file, "track(1)\r\ntrack(2)\r")
        assertEquals("track(1)\ntrack(2)\n", Files.readString(file))
        Files.writeString(file, "a\r\nb")
        assertEquals("a\nb", ScriptFiles.read(file))
    }

    @Test
    fun theStudioOpensOnTheDiscoInPlainKotlin() {
        val script = ScriptFiles.example(ScriptFiles.START_NAME)
        assertFalse('\r' in script)
        assertEquals(4, script.lines().count { it.trim().startsWith("track") })
        assertFalse("line(" in script, "a pattern in a string")
        assertEquals(ScriptFiles.START_NAME, ScriptFiles.EXAMPLES.keys.first())
    }

    @Test
    fun theFolderOfAScriptIsNoneOnceItIsGone(@TempDir dir: Path) {
        val file = Files.createDirectory(dir.resolve("stick")).resolve("jam.live.kts")
        assertEquals(dir.resolve("stick"), ScriptFiles.folder(file))
        Files.delete(dir.resolve("stick"))
        assertNull(ScriptFiles.folder(file))
        assertNull(ScriptFiles.folder(null))
    }
}
