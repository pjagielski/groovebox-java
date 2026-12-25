package io.groovebox.studio.score

import io.groovebox.live.jam
import io.groovebox.live.melody.C
import io.groovebox.live.param.LFO
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.clap
import io.groovebox.live.pattern.closedHat
import io.groovebox.live.pattern.cycle
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.loop
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrackNotesTest {
    private val tracks = TrackNotes.of(jam(bpm = 120, beats = 8) {
        track("drums") {
            + repeat(0.5).sample(closedHat, amp = 0.4)
            + repeat(1).sample(kick)
            + repeat(2).sample(clap, at = 1.02)
        }
        track("bass") {
            + Synth(0.0, 1.0, "sub", TimeVarMidiNote(33, 36), 0.9f) // A1, then C2 in the next bar
            + Synth(7.5, 1.0, "sub", TimeVarMidiNote(40), 0.5f)     // rings over the end of the loop
        }
        track("empty")
    })

    @Test
    fun drumsAreARowEachInTheKitsOrder() {
        assertEquals(listOf("kick", "closedHat", "clap"), tracks[0].drums.map { it.name })
        assertEquals((0..7).map { it.toDouble() }, tracks[0].drums[0].hits.map { it.beat })
        assertEquals(0.4f, tracks[0].drums[1].hits[0].amp)
        assertEquals(emptyList<MelodyNote>(), tracks[0].melody)
    }

    @Test
    fun aLoopIsARowOfBlocksAsLongAsItPlays() {
        val vox = TrackNotes.of(jam(beats = 8) { track("vox") { + cycle(4).loop("mk-vox-A", 4, at = 0.5) } }).single()
        assertEquals(listOf(DrumRow("mk-vox-A", listOf(DrumRow.Hit(0.5, 1f, 4.0), DrumRow.Hit(4.5, 1f, 4.0)))), vox.drums)
        assertEquals("", vox.sounding(0.2, emptyList()))
        assertEquals("mk-vox-A", vox.sounding(3.0, emptyList()))
    }

    @Test
    fun aMelodyIsDrawnFromItsLowestPitchToItsHighestAndAtLeastAnOctave() {
        assertEquals(31..43, tracks[1].range)
        assertEquals(C - 12..C, tracks[2].range)
        assertEquals(listOf(33, 36, 33), (0..2).map { tracks[1].melody[0].pitch(it) })
    }

    @Test
    fun whatSoundsIsToldInWords() {
        assertEquals("kick closedHat", tracks[0].sounding(2.1, emptyList()))
        assertEquals("closedHat", tracks[0].sounding(2.6, emptyList()))
        assertEquals("", tracks[0].sounding(-1.0, emptyList()))
        assertEquals("a1", tracks[1].sounding(0.4, listOf("Am9", "")))
        assertEquals("", tracks[1].sounding(2.0, listOf("Am9", "")))
        // the note over the loop's end, which there was none of before the first loop
        assertEquals("a1 e2", tracks[1].sounding(8.4, listOf("Am9", "")))
    }

    @Test
    fun aChordIsToldByItsName() {
        val pad = TrackNotes.of(jam(beats = 4) {
            track("pad") { listOf(57, 60, 64).forEach { + Synth(0.0, 2.0, "pad", TimeVarMidiNote(it), 1f) } }
        }).single()
        assertEquals("Am", pad.sounding(1.0, listOf("Am")))
        assertEquals("a3 c4 e4", pad.sounding(1.0, listOf("")))
    }

    @Test
    fun aNoteSoundsFromItsBeatAndForItsLength() {
        val note = MelodyNote(3.5, 1.0, listOf(60), 1f)
        assertTrue(note.sounds(3.5, 4.0, 3.5))
        assertFalse(note.sounds(3.4, 4.0, 3.4))
        assertFalse(note.sounds(0.4, 4.0, 0.4))
        assertTrue(note.sounds(0.4, 4.0, 4.4))
        assertFalse(note.sounds(0.5, 4.0, 4.5))
    }

    @Test
    fun theMastersBandHasARowToEachEffectThatIsOnForAsLongAsItIs() {
        val jam = jam(beats = 16) { master { djf(0.5); dub(0.2); crush(LFO(0, 0.4, 8)); dirty(0); stutter(4); beatRepeat(2, at = 7, length = 2) } }
        val rows = TrackNotes.master(jam)!!.drums.associate { row -> row.name to row.hits.single().let { it.beat to it.length } }
        assertEquals(mapOf("dub" to (0.0 to 16.0), "crush" to (0.0 to 16.0), "stutter" to (15.0 to 1.0), "beatRepeat" to (7.0 to 2.0)), rows)
        assertEquals("beatRepeat", TrackNotes.master(jam)!!.sounding(24.0, listOf("", "", "", "")))
        assertEquals(null, TrackNotes.master(jam(beats = 16) { }))
    }

    @Test
    fun aNoteThatRestsInABarIsNotToldOfInIt() {
        val lead = TrackNotes.of(jam(beats = 4) { track("lead") { + Synth(0.0, 1.0, "lead", TimeVarMidiNote(listOf(60, null))) } }).single()
        assertEquals(listOf("c4", ""), listOf(0.5, 4.5).map { lead.sounding(it, emptyList()) })
        assertTrue(60 in lead.range)
    }
}
