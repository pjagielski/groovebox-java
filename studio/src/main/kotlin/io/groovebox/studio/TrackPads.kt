package io.groovebox.studio

import io.groovebox.session.EngineSource
import javafx.css.PseudoClass
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Button
import javafx.scene.control.ToggleButton
import javafx.scene.control.Tooltip
import javafx.scene.layout.ColumnConstraints
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.RowConstraints

/**
 * The jam's tracks as the box's pads: a pad for each, bright as its notes are hit, white while it
 * is muted. A click calls [pick], which shows the track's code, and the M on the pad mutes it at once, for as long as the script goes on making a track by that name.
 */
class TrackPads(private val pick: (String) -> Unit) {
    private class Pad(val name: String, val node: HBox, val mute: ToggleButton)

    private val grid = GridPane()
    private var pads: List<Pad> = emptyList()
    private var source: EngineSource? = null

    /** The pads, to put in the transport bar; they share the width they are given. */
    val node: Node = grid.apply {
        hgap = GAP
        vgap = GAP
        minWidth = 0.0
    }

    /** Shows a pad for each of the tracks of [next], as they are now. */
    fun show(next: EngineSource) {
        source = next
        val names = (0 until next.lanes()).map(next::laneName)
        if (names != pads.map { it.name }) build(names)
    }

    /** Lights the pads of the tracks that sound, as [glows] has them. */
    fun refresh(glows: Map<String, Glow>) {
        val lanes = source ?: return
        pads.forEachIndexed { lane, pad ->
            if (lane >= lanes.lanes()) return
            val muted = lanes.muted(lane)
            pad.node.pseudoClassStateChanged(HIT, !muted && glows[pad.name] == Glow.HIT)
            pad.node.pseudoClassStateChanged(MUTED, muted)
            pad.mute.isSelected = muted
        }
    }

    private fun build(names: List<String>) {
        // more tracks than fit side by side go in two rows of lower pads
        val rows = if (names.size > ONE_ROW) 2 else 1
        val columns = (names.size + rows - 1) / rows
        pads = names.mapIndexed(::pad)
        grid.children.clear()
        grid.columnConstraints.setAll(List(columns) { ColumnConstraints().apply { percentWidth = 100.0 / columns } })
        grid.rowConstraints.setAll(List(rows) { RowConstraints().apply { percentHeight = 100.0 / rows } })
        pads.forEachIndexed { i, pad -> grid.add(pad.node, i % columns, i / columns) }
    }

    private fun pad(lane: Int, name: String): Pad {
        val face = Button(name).apply {
            styleClass += "track-pad-name"
            tooltip = Tooltip("Go to the code of $name")
            minWidth = 0.0
            maxWidth = Double.MAX_VALUE
            maxHeight = Double.MAX_VALUE
            setOnAction { pick(name) }
        }
        val mute = ToggleButton("M").apply {
            styleClass += "track-pad-mute"
            tooltip = Tooltip("Mute $name")
            accessibleText = "Mute $name"
            minWidth = USE_PREF
            maxHeight = Double.MAX_VALUE
            setOnAction { source?.setMuted(lane, isSelected) }
        }
        HBox.setHgrow(face, Priority.ALWAYS)
        val node = HBox(face, mute).apply {
            styleClass += "track-pad"
            alignment = Pos.CENTER_LEFT
            minWidth = 0.0
        }
        return Pad(name, node, mute)
    }

    private companion object {
        const val GAP = 8.0
        const val ONE_ROW = 5
        const val USE_PREF = Region.USE_PREF_SIZE
        val HIT: PseudoClass = PseudoClass.getPseudoClass("hit")
        val MUTED: PseudoClass = PseudoClass.getPseudoClass("muted")
    }
}
