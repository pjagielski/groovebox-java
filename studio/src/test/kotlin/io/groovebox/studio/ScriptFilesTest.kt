package io.groovebox.studio

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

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
        val script = ScriptFiles.start()
        assertFalse('\r' in script)
        assertEquals(4, script.lines().count { it.trim().startsWith("track") })
        assertFalse("line(" in script, "a pattern in a string")
        assertEquals(ScriptFiles.START_NAME, ScriptFiles.EXAMPLES.keys.first())
    }
}
