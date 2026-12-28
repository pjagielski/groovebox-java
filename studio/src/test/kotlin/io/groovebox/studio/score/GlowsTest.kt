package io.groovebox.studio.score

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import io.groovebox.live.pattern.Sample
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.source.Place
import io.groovebox.live.source.Written
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GlowsTest {
    private val a = Place(0, 1)
    private val b = Place(2, 3)
    private val line = Place(0, 9, line = true)

    private fun note(beat: Double, beats: Double, vararg places: Place, amp: Float = 1f) =
        Sample(beat, beats, "kick", amp, written = Written(places.toList()))

    private fun jam(vararg notes: Sample, muted: Boolean = false) = LiveJam(120.0, 4.0, listOf(LiveTrack("a", notes.toList(), muted = muted)))

    @Test
    fun aNoteIsBrightWhenItStartsDimmerWhileItIsHeldAndDarkOnceItIsOver() {
        val jam = jam(note(1.0, 1.0, a))

        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam, 0.9))
        assertEquals(mapOf(a to Glow.HIT), Glows.at(jam, 1.0))
        assertEquals(mapOf(a to Glow.HELD), Glows.at(jam, 1.5))
        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam, 2.0))
    }

    @Test
    fun aRunOfShortNotesAtOneWordFlickersRatherThanStaysBright() {
        val jam = jam(note(0.0, 0.25, a), note(0.25, 0.25, a))

        assertEquals(listOf(Glow.HIT, Glow.HELD, Glow.HIT, Glow.HELD), listOf(0.0, 0.2, 0.25, 0.45).map { Glows.at(jam, it)[a] })
    }

    @Test
    fun theBrighterNoteWinsAPlaceTwoShareAndALineIsNeverBright() {
        val jam = jam(note(0.0, 2.0, a, b, line), note(1.0, 1.0, b))

        assertEquals(mapOf(a to Glow.HELD, b to Glow.HIT, line to Glow.LINE), Glows.at(jam, 1.0))
    }

    @Test
    fun aNoteOverTheEndOfTheLoopRingsIntoTheNextButNotIntoTheFirst() {
        val jam = jam(note(3.5, 1.0, a))

        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam, 0.25))
        // the engine's loop may be several of the script's
        assertEquals(mapOf(a to Glow.HELD), Glows.at(jam, 4.25))
        assertEquals(mapOf(a to Glow.HIT), Glows.at(jam, 7.5))
    }

    @Test
    fun whatIsNotHeardIsNotLit() {
        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam(note(0.0, 1.0, a), muted = true), 0.0))
        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam(note(0.0, 1.0, a, amp = 0f)), 0.0))
        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam(note(0.0, 1.0, a)), 0.0, silent = setOf("a")))
        assertEquals(emptyMap<Place, Glow>(), Glows.at(jam(note(0.0, 1.0, a)), -1.0))
    }

    @Test
    fun aTracksPadIsAsBrightAsItsBrightestNoteWhereverThatIsWritten() {
        val jam = LiveJam(120.0, 4.0, listOf(
            LiveTrack("a", listOf(note(0.0, 2.0), note(1.0, 1.0))),
            LiveTrack("b", listOf(note(0.0, 2.0))),
            LiveTrack("c", listOf(note(3.0, 1.0))),
        ))

        assertEquals(mapOf("a" to Glow.HIT, "b" to Glow.HELD), Glows.tracks(jam, 1.0))
        assertEquals(mapOf("b" to Glow.HELD), Glows.tracks(jam, 1.0, silent = setOf("a")))
        assertEquals(emptyMap<String, Glow>(), Glows.tracks(jam, -1.0))
    }

    @Test
    fun aNoteThatRestsInABarIsNotLitInIt() {
        val lead = Synth(0.0, 1.0, "lead", TimeVarMidiNote(listOf(60, null)), written = Written(listOf(a)))
        val jam = LiveJam(120.0, 4.0, listOf(LiveTrack("lead", listOf(lead))))
        assertEquals(listOf(true, false, true), listOf(0.5, 4.5, 8.5).map { a in Glows.at(jam, it) })
    }
}
