package io.groovebox.studio.editor

import io.groovebox.live.JamBuilder
import io.groovebox.live.LiveJam
import io.groovebox.session.EngineSource
import io.groovebox.studio.score.BarChords
import io.groovebox.studio.score.BarRuler
import io.groovebox.studio.score.Rolls
import io.groovebox.studio.score.ScoreColours
import io.groovebox.studio.score.TrackBand
import io.groovebox.studio.score.TrackNotes
import javafx.scene.control.ScrollPane
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import kotlin.math.floor

/**
 * The script as a score: the bars of the loop along the top, and over the code of each track a band
 * with its notes. A track the script does not make by name, such as the drums of a pattern at the
 * top of the script, has no code of its own to be over, and its band stands under the ruler. The
 * script's `master { }` has a band as a track has, with its effects in place of notes.
 */
class Score(private val editor: ScriptEditor) {
    private val ruler = BarRuler()
    private val loose = VBox(1.0)
    private val looseScroll = ScrollPane(loose).apply {
        styleClass += "loose-bands"
        isFitToWidth = true
        hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        minHeight = 0.0
    }
    private var bands: Map<String, TrackBand> = emptyMap()

    /** Which bands have their notes; [layRolls] shows a change of it. */
    val rolls = Rolls()
    private var jam = LiveJam.silent()
    private var chords = listOf("")

    /** The ruler, the bands with no code, and the script with the rest. */
    val node: Region = VBox(ruler.node, looseScroll, editor.node).apply {
        styleClass += "score"
        VBox.setVgrow(editor.node, javafx.scene.layout.Priority.ALWAYS)
    }

    init {
        looseBands(emptyList())
    }

    /** Shows the tracks of the newest [next]; a band stays the same one while its track does. */
    fun show(next: LiveJam) {
        jam = next
        chords = BarChords.of(next)
        val made = editor.tracks
        val notes = TrackNotes.of(next) + listOfNotNull(TrackNotes.master(next))
        val before = bands
        bands = notes.associate { track ->
            val inCode = track.name in made
            val band = before[track.name]?.takeIf { (it.parent !== loose) == inCode }
                ?: TrackBand(track.name, if (inCode) ({ editor.fold(track.name, track.name !in editor.folded) }) else null) {
                    rolls.toggle(track.name)
                    layRolls()
                }
            band.show(track)
            track.name to band
        }
        layRolls()
    }

    /** Gives every band its notes or takes them, as [rolls] say, and the room it then needs. */
    fun layRolls() {
        bands.values.forEach { if (it.rolled != rolls.shown(it.name)) it.rolled = !it.rolled }
        val made = editor.tracks
        looseBands(bands.values.filter { it.name !in made })
        editor.showBands(bands.filterKeys { it in made })
    }

    /** Draws the bars and the bands at [beat] of playing, or still while [beat] is negative. */
    fun refresh(beat: Double, lanes: EngineSource, colours: ScoreColours) {
        val now = beat - floor(beat / jam.lengthBeats) * jam.lengthBeats
        ruler.show(chords, if (beat < 0) -1 else floor(now / jam.beatsPerBar).toInt(), colours)
        for (lane in 0 until lanes.lanes()) bands[lanes.laneName(lane)]?.refresh(beat, chords, lanes.muted(lane), colours)
        // the mix is no lane of the engine's, and has no mute
        if (jam.master.isNotEmpty()) bands[JamBuilder.MASTER]?.refresh(beat, chords, false, colours)
    }

    private fun looseBands(next: List<TrackBand>) {
        loose.children.setAll(next)
        // a script with no track of its own may have many: two or three show, and the rest scroll
        val height = next.sumOf { it.tall + 1 }
        looseScroll.isManaged = next.isNotEmpty()
        looseScroll.isVisible = next.isNotEmpty()
        looseScroll.prefHeight = height
        looseScroll.maxHeight = minOf(height, 2.5 * TrackBand.HEIGHT)
    }
}
