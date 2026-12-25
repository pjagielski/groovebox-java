package io.groovebox.studio.script

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TrackSectionsTest {
    @Test
    fun aTrackRunsFromItsNameToTheEndOfItsBlock() {
        val text = """
            bpm = 120
            track("drums") {
                + s("bd [hh hh]").also { }
            }

            track( "bass line", muted = true) { + line("0") }
            track("empty")
        """.trimIndent()
        assertEquals(listOf(Triple("drums", 1, 3), Triple("bass line", 5, 5), Triple("empty", 6, 6)), lines(text))
        val drums = TrackSections.of(text).first()
        assertEquals("track(\"drums\") {\n    + s(\"bd [hh hh]\").also { }\n}", text.substring(drums.start, drums.end))
    }

    @Test
    fun aBracketInAStringOrACommentIsNotOneOfTheCode() {
        val text = """
            track("a") {
                // an odd } here
                + s("bd ~ | }")
                /* and } here */
            }
            // track("gone") { }
            val word = "track(\"no\") {"
        """.trimIndent()
        assertEquals(listOf(Triple("a", 0, 4)), lines(text))
    }

    @Test
    fun aBlockStillBeingTypedEndsWhereTheNextTrackBegins() {
        val text = "track(\"a\") {\n  + s(\"bd\")\n\ntrack(\"b\") {\n  + s(\"hh\")\n}\n"
        assertEquals(listOf(Triple("a", 0, 1), Triple("b", 3, 5)), lines(text))
        assertEquals(listOf(Triple("a", 0, 1)), lines("track(\"a\") {\n  + s(\"bd\")\n\n"))
    }

    @Test
    fun thereIsOneBandToATrackAndOneToALine() {
        assertEquals(listOf(Triple("a", 0, 0)), lines("track(\"a\") { }; track(\"b\") { }"))
        assertEquals(listOf(Triple("a", 0, 0)), lines("track(\"a\") { }\ntrack(\"a\") { }"))
        assertEquals(emptyList<Any>(), lines(""))
    }

    @Test
    fun theMasterIsASectionAmongTheTracksAndEndsAsTheyDo() {
        val text = "track(\"a\") {\n  // master {\n}\n\nmaster {\n  dub(0.2)\n}\ntrack(\"b\") { }"
        assertEquals(listOf(Triple("a", 0, 2), Triple("master", 4, 6), Triple("b", 7, 7)), lines(text))
        assertEquals(listOf(false, true, false), TrackSections.of(text).map { it.master })
        assertEquals(listOf(Triple("master", 0, 1), Triple("b", 3, 3)), lines("master {\n  dub(0.2)\n\ntrack(\"b\") { }"))
    }

    private fun lines(text: String) = TrackSections.of(text).map { Triple(it.name, it.first, it.last) }
}
