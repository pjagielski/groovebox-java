package io.groovebox.studio

import io.groovebox.live.jam
import io.groovebox.live.melody.A
import io.groovebox.live.melody.C
import io.groovebox.live.pattern.Synth
import io.groovebox.live.pattern.TimeVarMidiNote
import io.groovebox.live.pattern.clap
import io.groovebox.live.pattern.closedHat
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TrackPreviewTest {
    private val jam = jam(bpm = 120, beats = 8) {
        track("drums") {
            + repeat(0.5).sample(closedHat, amp = 0.4)
            + repeat(1).sample(kick)
            + repeat(2).sample(clap, at = 1.02)                  // a little late, on the step all the same
        }
        track("bass") {
            + Synth(0.0, 1.0, "sub", TimeVarMidiNote(33, 36), 0.9f) // A1, then C2 in the next bar
            + Synth(3.5, 1.0, "sub", TimeVarMidiNote(40), 0.5f)     // rings into the second bar
        }
        track("empty")
    }

    @Test
    fun aDrumTrackIsARowForEachDrumInTheKitsOrder() {
        val drums = TrackPreviews.of(jam).first() as DrumPreview
        assertEquals(listOf("kick", "closedHat", "clap"), drums.rows.map { it.name })
        assertEquals(2, drums.bars)

        val kick = drums.rows[0].steps(1, 4)
        assertEquals(listOf(0, 4, 8, 12), kick.indices.filter { kick[it] > 0 })
        val clap = drums.rows[2].steps(0, 4)
        assertEquals(listOf(4, 12), clap.indices.filter { clap[it] > 0 })
        assertEquals(0.4f, drums.rows[1].steps(0, 4)[2])
    }

    @Test
    fun aMelodyShowsTheNotesOfEachBarAtThatBarsPitch() {
        val bass = TrackPreviews.of(jam)[1] as MelodyPreview
        assertEquals(listOf(0.0, 3.5), bass.inBar(0).map { it.beat })
        assertEquals(listOf(3.5), bass.inBar(1).map { it.beat })
        assertEquals(33, bass.notes[0].pitch(0))
        assertEquals(36, bass.notes[0].pitch(1))
        assertEquals(33, bass.notes[0].pitch(2))
        // from the lowest it ever plays to the highest, widened both ways to an octave
        assertEquals(31..43, bass.range)
    }

    @Test
    fun aTrackWithNothingIsAnEmptyRollAndOneWithBothIsTwo() {
        assertEquals(listOf("drums", "bass", "empty"), TrackPreviews.of(jam).map { it.name })
        val both = jam(beats = 4) {
            track("mixed") {
                + repeat(1).sample(kick)
                + Synth(0.0, 1.0, "pluck", TimeVarMidiNote(A), 1f)
            }
        }
        assertEquals(listOf("mixed", "mixed · synth"), TrackPreviews.of(both).map { it.name })
        assertEquals(C - 12..C, (TrackPreviews.of(jam(beats = 4) { track("x") })[0] as MelodyPreview).range)
    }

    @Test
    fun theBarOfABeatCountsFromTheStartOfPlaying() {
        val bass = TrackPreviews.of(jam)[1]
        assertEquals(0, bass.barAt(3.99))
        assertEquals(1, bass.barAt(4.0))
        assertEquals(5, bass.barAt(21.0))
    }

    @Test
    fun pitchesAreNamedAsTheBoxNamesThem() {
        assertEquals("c4", TrackScreen.nameOf(60))
        assertEquals("a1", TrackScreen.nameOf(33))
    }
}
