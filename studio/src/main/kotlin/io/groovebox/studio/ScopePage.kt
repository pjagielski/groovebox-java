package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.session.EngineSource
import io.groovebox.ui.ScopeView
import io.groovebox.ui.SpectrumView
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.control.ToggleButton
import javafx.scene.control.ToggleGroup
import javafx.scene.control.Tooltip
import javafx.scene.layout.HBox
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane

/**
 * The page that shows the sound itself, in one of two ways: the master as waves in time, or each
 * track by pitch. Only the way that is shown listens to the engine, and it opens as it was left.
 */
class ScopePage(width: Double, height: Double, source: EngineSource) {
    private val waves = ScopeView(width, height)
    private val spectrum = SpectrumView(width, height, source)
    private var live: AudioEngine.LiveSession? = null
    private var byPitch = false
    private val switch = ToggleGroup()
    private val screens = StackPane()

    /** The page, as wide as it is given room for. */
    val node: Region

    init {
        fun way(name: String, id: String, tells: String, pitch: Boolean) = ToggleButton(name).apply {
            this.id = id
            toggleGroup = switch
            isSelected = pitch == byPitch
            tooltip = Tooltip(tells)
            setOnAction {
                // one of the two is always on
                isSelected = true
                turnTo(pitch)
            }
        }
        val ways = HBox(5.0, way("Waves", "scope-waves", "The master as an oscilloscope", false),
            way("Spectrum", "scope-spectrum", "How loud each track is at each pitch, and where they meet", true)).apply {
            id = "scope-ways"
            alignment = Pos.CENTER_LEFT
            padding = Insets(0.0, 0.0, 0.0, 544.0)
            prefHeight = 50.0
            setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE)
            stylesheets += ScopeView::class.java.getResource("engine.css")!!.toExternalForm()
            // it lies over the page, whose own buttons are beside it
            isPickOnBounds = false
        }
        StackPane.setAlignment(ways, Pos.TOP_LEFT)
        screens.children.setAll(waves.node())
        node = ScaledPage(StackPane(screens, ways), width, height) {
            if (waves.width != it) waves.width = it
            if (spectrum.width != it) spectrum.width = it
        }
    }

    /** Shows what [next] plays, or nothing when it is null. */
    fun observe(next: AudioEngine.LiveSession?) {
        live = next
        waves.observe(if (byPitch) null else next)
        spectrum.observe(if (byPitch) next else null)
    }

    /** Draws the page at [now], in nanos, and at [beat], which is negative while nothing plays. */
    fun refresh(now: Long, beat: Double) = if (byPitch) spectrum.refresh(now, beat) else waves.refresh(beat)

    private fun turnTo(pitch: Boolean) {
        if (byPitch == pitch) return
        byPitch = pitch
        screens.children.setAll(if (pitch) spectrum.node() else waves.node())
        observe(live)
    }
}
