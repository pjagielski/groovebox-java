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
    fun theSampleScriptIsThereWithItsTracks() {
        val sample = ScriptFiles.sample()
        assertFalse('\r' in sample)
        assertEquals(3, sample.lines().count { it.trim().startsWith("track") })
    }
}
