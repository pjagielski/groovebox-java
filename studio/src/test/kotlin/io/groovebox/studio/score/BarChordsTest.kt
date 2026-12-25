package io.groovebox.studio.score

import io.groovebox.live.LiveJam
import io.groovebox.live.jam
import io.groovebox.live.melody.G
import io.groovebox.live.melody.line
import io.groovebox.live.melody.low
import io.groovebox.live.melody.progression
import io.groovebox.live.melody.voiced
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import io.groovebox.live.pattern.synth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BarChordsTest {
    private val chords = progression("Am9 Fmaj9 Dm9 E7b9")

    @Test
    fun aBarIsNamedByTheChordItsNotesAreOf() {
        val voiced = jam(beats = 32) { track("pad") { + chords.voiced(around = G.low()).synth("pad") } }
        assertEquals(listOf("Am9", "Fmaj9", "Dm9", "E7♭9", "Am9", "Fmaj9", "Dm9", "E7♭9"), BarChords.of(voiced))

        // a line over the chords names them as well, and drums name none
        val line = jam(beats = 16) {
            track("drums") { + repeat(1).sample(kick) }
            track("bass") { + line("0").over(chords).synth("sub") }
        }
        assertEquals(listOf("Am9", "Fmaj9", "Dm9", "E7♭9"), BarChords.of(line))
    }

    @Test
    fun aBarWithNoChordHasNoName() {
        assertEquals(listOf("", ""), BarChords.of(jam(beats = 8) { track("drums") { + repeat(1).sample(kick) } }))
        assertEquals(listOf(""), BarChords.of(LiveJam.silent()))
    }

    @Test
    fun theLastBarMayBeShort() {
        assertEquals(3, BarChords.bars(LiveJam(120.0, 9.0, emptyList())))
        assertEquals(3, BarChords.bars(LiveJam(120.0, 9.0, emptyList(), beatsPerBar = 3)))
    }
}
