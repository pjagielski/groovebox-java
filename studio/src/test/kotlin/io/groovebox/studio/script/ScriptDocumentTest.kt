package io.groovebox.studio.script

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ScriptDocumentTest {
    private val document = ScriptDocument()

    @Test
    fun anExampleIsANewScriptUnderItsOwnName() {
        val text = document.example("sample.live.kts")
        assertNull(document.file)
        assertFalse(document.modified(text))
        assertEquals("sample.live.kts (not saved)", document.label(text))
        assertEquals("sample.live.kts — Groovebox Studio", document.title(text))
        assertTrue(document.modified("$text "))
        assertEquals("• sample.live.kts — Groovebox Studio", document.title("$text "))
    }

    @Test
    fun aScriptSavedIsKeptInItsFileFromThenOn(@TempDir dir: Path) {
        document.example("sample.live.kts")
        val file = dir.resolve("mine.live.kts")
        document.save("bpm = 100.0", file)
        assertEquals(file, document.file)
        assertEquals(dir, document.folder)
        assertEquals("mine.live.kts", document.label("bpm = 100.0"))
        assertEquals("mine.live.kts (modified)", document.label("bpm = 101.0"))
        assertEquals("bpm = 100.0", ScriptDocument().open(file))
    }

    @Test
    fun aScriptThatCannotBeReadOrWrittenLeavesTheOneThatIsOpen(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("mine.live.kts"), "bpm = 100.0")
        document.open(file)
        assertThrows(IOException::class.java) { document.open(dir.resolve("gone.live.kts")) }
        assertThrows(IOException::class.java) { document.save("bpm = 101.0", dir.resolve("gone/mine.live.kts")) }
        assertEquals(file, document.file)
        assertTrue(document.modified("bpm = 101.0"), "it is still not saved")
    }
}
