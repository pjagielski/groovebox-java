package io.groovebox.studio

import io.groovebox.live.engine.Knob
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.Pane
import kotlin.math.ceil

/**
 * Where a track's knobs stand: [columns] of them in [rows], [beside] the code or, where its lines are
 * too long even for two columns, below it, with [room] pixels left free after the code for what of them hangs over.
 */
data class KnobPlan(val columns: Int, val rows: Int, val beside: Boolean, val room: Int) {
    companion object {
        /** The rooms come in steps of so many pixels, each a style of its own. */
        const val ROOM_STEP = 8
        private const val COLUMNS = 3
        private const val GAP = 16.0
        /** The space over the knobs, and under them. */
        const val PADDING = 6.0

        /**
         * The place for [count] knobs by code of [lines], each so many letters long, where [width]
         * pixels are free for both, a line is [line] high and a letter [letter] wide.
         */
        fun of(count: Int, lines: List<Int>, width: Double, line: Double, letter: Double): KnobPlan {
            for (columns in minOf(COLUMNS, count) downTo minOf(2, count)) {
                val rows = rows(count, columns)
                val height = rows * KnobNode.HEIGHT + 2 * PADDING
                // only the lines the knobs are by have to leave room for them
                val beside = lines.take(ceil(height / line).toInt())
                if ((beside.maxOrNull() ?: 0) * letter + GAP + columns * KnobNode.WIDTH <= width) {
                    return KnobPlan(columns, rows, true, stepped(height - lines.size * line))
                }
            }
            val across = (width / KnobNode.WIDTH).toInt().coerceIn(1, count)
            val down = rows(count, across)
            return KnobPlan(across, down, false, stepped(down * KnobNode.HEIGHT + 2 * PADDING))
        }

        private fun rows(count: Int, columns: Int) = (count + columns - 1) / columns

        private fun stepped(room: Double) = ceil(room.coerceAtLeast(0.0) / ROOM_STEP).toInt() * ROOM_STEP
    }
}

/**
 * The knobs of the tracks whose code shows, laid over the editor and moving with the code as it is
 * scrolled. A knob turned is kept until it is [take]n, once a frame, as the mouse may move many
 * times in one and the script is written again for each.
 */
class KnobRack(private val scrolled: (Double) -> Unit) {
    private inner class Panel : Pane() {
        val nodes = LinkedHashMap<Knob, KnobNode>()
        var plan = KnobPlan(1, 1, true, 0)
        var first = 0
        var lines = 1

        init {
            isManaged = false
            isPickOnBounds = false
            addEventHandler(ScrollEvent.SCROLL) { event ->
                scrolled(event.deltaY)
                event.consume()
            }
        }

        override fun layoutChildren() {
            nodes.values.forEachIndexed { i, node ->
                node.resizeRelocate(i % plan.columns * KnobNode.WIDTH, i / plan.columns * KnobNode.HEIGHT, KnobNode.WIDTH, KnobNode.HEIGHT)
            }
        }
    }

    private val panels = LinkedHashMap<String, Panel>()
    private var knobs: Map<Pair<String, Knob>, ScriptKnob> = emptyMap()
    private var turned: Pair<Pair<String, Knob>, String>? = null

    /** Called when the hand lets go of a knob. */
    var onRelease: (ScriptKnob) -> Unit = {}

    /** The knobs, to lay over the code; between them the mouse reaches it. */
    val node: Pane = Pane().apply { isPickOnBounds = false }

    /** The number of the knob in use or under the mouse, or null. */
    val pointedAt: ScriptKnob?
        get() = panels.entries.firstNotNullOfOrNull { (track, panel) ->
            panel.nodes.entries.firstOrNull { it.value.pointedAt }?.let { knobs[track to it.key] }
        }

    /** Shows the [next] knobs of the tracks in the sections, each by its plan, in [colours]. */
    fun show(next: Map<TrackSection, Pair<List<ScriptKnob>, KnobPlan>>, colours: ScoreColours) {
        knobs = next.values.flatMap { it.first }.associateBy { it.track to it.knob }
        val tracks = next.keys.map { it.name }.toSet()
        (panels.keys - tracks).toList().forEach { node.children -= panels.remove(it) }
        for ((section, shown) in next) {
            val panel = panels.getOrPut(section.name) { Panel().also { node.children += it } }
            panel.plan = shown.second
            panel.first = section.first
            panel.lines = section.lines
            val wanted = shown.first.map { it.knob }
            if (panel.nodes.keys.toList() != wanted) {
                // a knob still there stays the one the hand may be on
                val before = LinkedHashMap(panel.nodes)
                panel.nodes.clear()
                wanted.forEach { knob -> panel.nodes[knob] = before[knob] ?: knobNode(section.name to knob) }
                panel.children.setAll(panel.nodes.values)
            }
            shown.first.forEach { panel.nodes.getValue(it.knob).show(it, colours) }
            panel.resize(panel.plan.columns * KnobNode.WIDTH, panel.plan.rows * KnobNode.HEIGHT)
            panel.requestLayout()
        }
    }

    /**
     * Puts the knobs by their code: [top] tells where the first line of a track is now, given its
     * first line and how many it has, or null when none of it is in sight; [line] is a line's height.
     */
    fun place(line: Double, right: Double, top: (Int, Int) -> Double?) {
        for (panel in panels.values) {
            val y = top(panel.first, panel.lines)
            panel.isVisible = y != null
            if (y == null) continue
            panel.layoutX = Math.round(if (panel.plan.beside) right - panel.width else BarRuler.LEFT).toDouble()
            panel.layoutY = Math.round(y + KnobPlan.PADDING + if (panel.plan.beside) 0.0 else panel.lines * line).toDouble()
        }
    }

    /** [knob] as the script has it now, or as it was if it is there no more. */
    fun now(knob: ScriptKnob): ScriptKnob = knobs[knob.track to knob.knob] ?: knob

    /** The knob turned since the last call, as the script has it, with the number it is to have; or null. */
    fun take(): Pair<ScriptKnob, String>? {
        val (key, written) = turned ?: return null
        turned = null
        return knobs[key]?.let { it to written }
    }

    private fun knobNode(key: Pair<String, Knob>) =
        KnobNode({ turned = key to it }, { knobs[key]?.let(onRelease) })
}
