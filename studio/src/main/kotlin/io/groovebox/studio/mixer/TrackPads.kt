package io.groovebox.studio.mixer

import io.groovebox.audio.MixLevels
import io.groovebox.live.JamBuilder
import io.groovebox.session.EngineSource
import io.groovebox.studio.score.Glow
import javafx.css.PseudoClass
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.ToggleButton
import javafx.scene.control.Tooltip
import javafx.scene.layout.ColumnConstraints
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.RowConstraints
import javafx.scene.layout.VBox

/**
 * The jam's tracks as the box's pads, which are its mixer too: a pad for each, bright as its notes
 * are hit, white while it is muted. A click on its name calls [pick], which shows the track's code;
 * the M mutes it at once, for as long as the script goes on making a track by that name; and along
 * its bottom are its level and the fader of its gain, which is a number in the script. The last two,
 * dark as the box's screens are, are of the whole mix: the filter over it, which is a number of the
 * script's `master { }`, and the level of the master.
 */
class TrackPads(private val pick: (String) -> Unit) {
    private class Pad(val name: String, val node: Region, val mute: ToggleButton, val gain: Label, val fader: PadFader,
                      val hint: Tooltip)

    private val grid = GridPane()
    private var pads: List<Pad> = emptyList()
    private var source: EngineSource? = null
    private var turned: Pair<String, String>? = null
    private val masterLevel = PadFader(null)
    private val masterPeak = Label().apply { styleClass += "track-pad-gain" }
    private val masterFace = Button(JamBuilder.MASTER).apply {
        styleClass += "track-pad-name"
        tooltip = Tooltip("Go to the code of the master { }")
        minWidth = 0.0
        maxWidth = Double.MAX_VALUE
        maxHeight = Double.MAX_VALUE
        setOnAction { pick(JamBuilder.MASTER) }
        HBox.setHgrow(this, Priority.ALWAYS)
    }
    private val master = VBox(HBox(masterFace, masterPeak), masterLevel)
    private var toggleFilter = {}
    private var turnFilter: (Double) -> Unit = {}
    private var releaseFilter = {}
    private val filterFace = Button("filter").apply {
        styleClass += "track-pad-name"
        minWidth = 0.0
        maxWidth = Double.MAX_VALUE
        maxHeight = Double.MAX_VALUE
        tooltip = Tooltip("Turn a low-pass at 600 Hz on, or the filter off")
        setOnAction { toggleFilter() }
        HBox.setHgrow(this, Priority.ALWAYS)
    }
    private val filterTells = Label().apply { styleClass += "track-pad-gain" }
    private val filterFader = FilterFader({ turnFilter(it) }, { releaseFilter() })
    private val filterHint = Tooltip()
    private val filter = VBox(HBox(filterFace, filterTells), filterFader)
    // the loudest of late, held long enough to be read
    private var peak = 0.0
    private var peakUntil = 0L

    /** Called with a track's name when the hand lets go of its fader. */
    var onRelease: (String) -> Unit = {}

    /** The track whose fader is in use or under the mouse, or null. */
    val pointedAt: String? get() = pads.firstOrNull { it.fader.pointedAt }?.name

    /** Whether the filter's fader is in use or under the mouse. */
    val filterPointedAt: Boolean get() = filterFader.pointedAt

    /** The pads, to put in the transport bar; they share the width they are given. */
    val node: Node = grid.apply {
        hgap = GAP
        vgap = GAP
        minWidth = 0.0
    }

    init {
        master.styleClass += "track-master"
        (master.children.first() as HBox).alignment = Pos.CENTER_LEFT
        framed(master, masterPeak)
        filter.styleClass += "track-master"
        (filter.children.first() as HBox).alignment = Pos.CENTER_LEFT
        framed(filter, filterTells)
        Tooltip.install(filterFader, filterHint)
        showFilter(FilterScale.OFF, true)
        Tooltip.install(master, Tooltip("The loudest the master has been in the last two seconds, in dB before the limiter.\n" +
            "Over 0 the limiter holds it down: turn the tracks down for a cleaner sound"))
    }

    /** Shows a pad for each of the tracks of [next], as they are now. */
    fun show(next: EngineSource) {
        source = next
        val names = (0 until next.lanes()).map(next::laneName)
        if (names != pads.map { it.name } || grid.children.isEmpty()) build(names)
    }

    /**
     * Lights the pads of the tracks that sound, as [glows] has them, and moves their meters on to
     * [levels] at [now], in nanoseconds. [gain] tells the gain of a track, and [settable] whether the
     * script has a place for another.
     */
    fun refresh(glows: Map<String, Glow>, levels: MixLevels, now: Long, gain: (String) -> Double, settable: (String) -> Boolean) {
        val lanes = source ?: return
        var channel = 0
        pads.forEachIndexed { lane, pad ->
            if (lane >= lanes.lanes()) return@forEachIndexed
            val muted = lanes.muted(lane)
            pad.node.pseudoClassStateChanged(HIT, !muted && glows[pad.name] == Glow.HIT)
            pad.node.pseudoClassStateChanged(MUTED, muted)
            pad.mute.isSelected = muted
            // a track may be several of the engine's, whose loudest is taken as near enough their sum
            val channels = lanes.laneChannels(lane)
            val loudest = (channel until channel + channels).maxOfOrNull(levels::track) ?: 0f
            channel += channels
            val level = gain(pad.name)
            pad.fader.show(level, muted, settable(pad.name))
            pad.fader.refresh(loudest.toDouble())
            val told = LevelScale.decibels(level)
            // a narrow pad has no room for the number, and tells it here
            val hint = "Gain of ${pad.name}: $told dB. " + if (settable(pad.name)) "Drag to change it in the script, with Shift slowly"
                else "It is worked out in the script, so it is changed there"
            if (pad.hint.text != hint) {
                pad.gain.text = told
                pad.hint.text = hint
                pad.fader.accessibleText = "Gain of ${pad.name}, $told dB"
            }
        }
        masterLevel.refresh(levels.master().toDouble())
        if (levels.master() >= peak || now > peakUntil) {
            peak = levels.master().toDouble()
            peakUntil = now + HOLD_NANOS
            masterPeak.text = LevelScale.decibels(peak)
            master.pseudoClassStateChanged(OVER, peak > 1)
        }
    }

    /**
     * Has the filter's name call [toggle], and its fader [turn] with each position the hand gives it
     * and [release] when the hand lets go.
     */
    fun onFilter(toggle: () -> Unit, turn: (Double) -> Unit, release: () -> Unit) {
        toggleFilter = toggle
        turnFilter = turn
        releaseFilter = release
    }

    /** Shows the filter at [position]; it is [settable] if the script has a number for it, or a place for one. */
    fun showFilter(position: Double, settable: Boolean) {
        filterFader.show(position, settable)
        val told = FilterScale.tells(position)
        if (filterTells.text == told && filterFace.isDisabled == !settable) return
        filterFace.isDisable = !settable
        filterTells.text = told
        filterFader.accessibleText = "Master filter, $told"
        filterHint.text = "The filter over the whole mix: $told. " + if (settable) "Drag left to take off the top, right the bottom, " +
            "with Shift slowly, and the script's master { } has the number. A double click turns it off"
            else "It is worked out in the script, so it is changed there"
        filter.pseudoClassStateChanged(ON, position != FilterScale.OFF)
    }

    /** The track whose fader was moved since the last call, with the gain it is to have; or null. */
    fun take(): Pair<String, String>? = turned.also { turned = null }

    private fun build(names: List<String>) {
        // more tracks than fit side by side go in two rows; the filter and the master come last
        val cells = names.size + 2
        val rows = if (cells > ONE_ROW) 2 else 1
        val columns = (cells + rows - 1) / rows
        pads = names.mapIndexed(::pad)
        grid.children.clear()
        grid.columnConstraints.setAll(List(columns) { ColumnConstraints().apply { percentWidth = 100.0 / columns } })
        grid.rowConstraints.setAll(List(rows) { RowConstraints().apply { percentHeight = 100.0 / rows } })
        pads.forEachIndexed { i, pad -> grid.add(pad.node, i % columns, i / columns) }
        // beside one another, as the sound goes through them
        val last = listOf(filter, master)
        last.forEachIndexed { i, pad -> grid.add(pad, columns - last.size + i, rows - 1) }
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
        val gain = Label().apply { styleClass += "track-pad-gain" }
        val fader = PadFader({ turned = name to it }, { onRelease(name) })
        val hint = Tooltip()
        Tooltip.install(fader, hint)
        HBox.setHgrow(face, Priority.ALWAYS)
        val top = HBox(face, gain, mute).apply { alignment = Pos.CENTER_LEFT }
        val node = framed(VBox(top, fader).apply { styleClass += "track-pad" }, gain)
        return Pad(name, node, mute, gain, fader, hint)
    }

    // a pad with [told] in its corner for as long as there is room for it by the name
    private fun framed(pad: VBox, told: Label) = pad.apply {
        alignment = Pos.CENTER
        minWidth = 0.0
        minHeight = USE_PREF
        maxHeight = Double.MAX_VALUE
        told.minWidth = USE_PREF
        told.managedProperty().bind(told.visibleProperty())
        told.visibleProperty().bind(widthProperty().greaterThan(ROOM_FOR_GAIN))
    }

    private companion object {
        const val GAP = 8.0
        const val ONE_ROW = 6
        const val ROOM_FOR_GAIN = 116.0
        const val HOLD_NANOS = 2_000_000_000L
        const val USE_PREF = Region.USE_PREF_SIZE
        val HIT: PseudoClass = PseudoClass.getPseudoClass("hit")
        val ON: PseudoClass = PseudoClass.getPseudoClass("on")
        val OVER: PseudoClass = PseudoClass.getPseudoClass("over")
        val MUTED: PseudoClass = PseudoClass.getPseudoClass("muted")
    }
}
