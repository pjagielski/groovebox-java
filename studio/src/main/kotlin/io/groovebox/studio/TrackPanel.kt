package io.groovebox.studio

import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Button
import javafx.scene.control.ToggleButton
import javafx.scene.control.ToggleGroup
import javafx.scene.control.Tooltip
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.VBox

/**
 * The tracks of the jam under the code, as the box shows its own: a chip for each track to pick
 * it, and the screen drawing the one picked, a bar at a time. While the jam plays the screen
 * follows the playhead; while it is stopped, ‹ and › turn its bars.
 *
 * The track picked stays picked from one evaluation to the next while the script still has it.
 */
class TrackPanel {
    private val screen = TrackScreen()
    private val chips = HBox(6.0)
    private val chipGroup = ToggleGroup()
    private val previousBar = Button("‹").apply {
        id = "studio-previous-bar"
        tooltip = Tooltip("The bar before, while nothing plays")
        setOnAction { turn(-1) }
    }
    private val nextBar = Button("›").apply {
        id = "studio-next-bar"
        tooltip = Tooltip("The bar after, while nothing plays")
        setOnAction { turn(1) }
    }
    private var previews: List<TrackPreview> = emptyList()
    private var picked: String? = null
    private var shownBar = 0

    /** The chips over the screen, to put under the code. */
    val node: Node = run {
        val gap = Region()
        HBox.setHgrow(gap, Priority.ALWAYS)
        val bar = HBox(6.0, chips, gap, previousBar, nextBar)
        bar.alignment = Pos.CENTER_LEFT
        chips.alignment = Pos.CENTER_LEFT
        VBox(6.0, bar, screen.node).apply {
            padding = Insets(6.0, 8.0, 8.0, 8.0)
            styleClass += "tracks"
        }
    }

    /** Shows the tracks of the newest jam, keeping the one picked if it is still there. */
    fun show(next: List<TrackPreview>) {
        val names = next.map { it.name }
        if (names != previews.map { it.name }) {
            chips.children.setAll(names.map { name ->
                ToggleButton(name).apply {
                    styleClass += "track-chip"
                    toggleGroup = chipGroup
                    setOnAction {
                        picked = name
                        // a chip clicked again stays picked: there is always a track on the screen
                        isSelected = true
                    }
                }
            })
        }
        previews = next
        if (picked !in names) picked = names.firstOrNull()
        chips.children.forEach { (it as ToggleButton).isSelected = it.text == picked }
        shownBar = shownBar.coerceIn(0, (preview()?.bars ?: 1) - 1)
    }

    /** Draws the screen at [beat] of playing, or at the bar turned to while [beat] is negative. */
    fun refresh(beat: Double) {
        val playing = beat >= 0
        previousBar.isDisable = playing || shownBar == 0
        nextBar.isDisable = playing || shownBar >= (preview()?.bars ?: 1) - 1
        screen.draw(preview(), beat, shownBar)
    }

    private fun preview() = previews.firstOrNull { it.name == picked }

    private fun turn(by: Int) {
        shownBar = (shownBar + by).coerceIn(0, (preview()?.bars ?: 1) - 1)
    }
}
