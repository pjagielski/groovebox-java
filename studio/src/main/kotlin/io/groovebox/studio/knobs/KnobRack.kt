package io.groovebox.studio.knobs

import io.groovebox.live.engine.Knob
import io.groovebox.studio.score.BarRuler
import io.groovebox.studio.score.ScoreColours
import io.groovebox.studio.script.TrackSection
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.Pane
import kotlin.math.ceil

/** So many knobs that stand together, in rows, from so many lines under the [top] of the track's code. */
data class KnobGroup(val count: Int, val top: Double)

/**
 * Where a track's knobs stand: in [groups], each by the lines its numbers are on, as a knob is looked
 * for where its number was typed. They have up to so many [columns], [beside] the code or, where its
 * lines are too long even for two columns, all below it, with [room] pixels left free after the code
 * for what of them hangs over.
 */
data class KnobPlan(val columns: Int, val beside: Boolean, val room: Int, val groups: List<KnobGroup>) {
    companion object {
        /** The rooms come in steps of so many pixels, each a style of its own. */
        const val ROOM_STEP = 8
        private const val COLUMNS = 3
        private const val GAP = 16.0
        /** The space over the knobs, and under them. */
        const val PADDING = 6.0

        /**
         * The place for the knobs whose numbers are on the lines [at], in order and counted from the
         * track's first, by code of [lines], each so many letters long, where [width] pixels are free
         * for both, a line is [line] high and a letter [letter] wide.
         */
        fun of(at: List<Int>, lines: List<Int>, width: Double, line: Double, letter: Double): KnobPlan {
            val most = minOf(COLUMNS, at.size) downTo minOf(2, at.size)
            // where a long line is in the way of a knob by its number, the top of the code may do
            for (placed in listOf<(Int) -> List<KnobGroup>>({ byNumbers(at, it, lines.size, line) }, { listOf(KnobGroup(at.size, 0.0)) })) {
                for (columns in most) {
                    val groups = placed(columns)
                    val free = groups.all { group ->
                        // only the lines the knobs are by have to leave room for them
                        val bottom = ceil(group.top + height(group.count, columns, line)).toInt().coerceAtMost(lines.size)
                        val longest = (group.top.toInt() until bottom).maxOfOrNull { lines[it] } ?: 0
                        longest * letter + GAP + columns * KnobNode.WIDTH <= width
                    }
                    if (free) return KnobPlan(columns, true, room(groups.last(), columns, lines.size, line), groups)
                }
            }
            val across = (width / KnobNode.WIDTH).toInt().coerceIn(1, at.size)
            val below = KnobGroup(at.size, lines.size.toDouble())
            return KnobPlan(across, false, room(below, across, lines.size, line), listOf(below))
        }

        // a knob joins the group before it when its number is on a line that one is by already, and
        // begins its own when it is further down
        private fun byNumbers(at: List<Int>, columns: Int, lines: Int, line: Double): List<KnobGroup> {
            val groups = mutableListOf<KnobGroup>()
            for (number in at) {
                val last = groups.lastOrNull()
                val bottom = if (last == null) 0.0 else last.top + height(last.count, columns, line)
                if (last != null && number < bottom) groups[groups.lastIndex] = last.copy(count = last.count + 1)
                // from the line before, so that the dial and not the name over it is by the number
                else groups += KnobGroup(1, maxOf(number - 1.0, bottom))
            }
            // up from the end of the code, as far as there is room, rather than over it
            var end = lines.toDouble()
            for (i in groups.indices.reversed()) {
                val group = groups[i]
                groups[i] = group.copy(top = minOf(group.top, end - height(group.count, columns, line)))
                end = groups[i].top
            }
            var bottom = 0.0
            for ((i, group) in groups.withIndex()) {
                groups[i] = group.copy(top = maxOf(group.top, bottom))
                bottom = groups[i].top + height(group.count, columns, line)
            }
            return groups
        }

        private fun height(count: Int, columns: Int, line: Double) =
            ((count + columns - 1) / columns * KnobNode.HEIGHT + 2 * PADDING) / line

        private fun room(last: KnobGroup, columns: Int, lines: Int, line: Double): Int {
            val over = (last.top + height(last.count, columns, line) - lines) * line
            // what is over by a rounding is not over
            return ceil((over - 1e-6).coerceAtLeast(0.0) / ROOM_STEP).toInt() * ROOM_STEP
        }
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
        var plan = KnobPlan(1, true, 0, emptyList())
        var first = 0
        var lines = 1
        var line = 17.0

        init {
            isManaged = false
            isPickOnBounds = false
            addEventHandler(ScrollEvent.SCROLL) { event ->
                scrolled(event.deltaY)
                event.consume()
            }
        }

        public override fun layoutChildren() {
            val left = nodes.values.iterator()
            for (group in plan.groups) {
                val top = Math.round(group.top * line + KnobPlan.PADDING)
                repeat(group.count) { i ->
                    if (left.hasNext()) left.next().resizeRelocate(
                        i % plan.columns * KnobNode.WIDTH, top + i / plan.columns * KnobNode.HEIGHT, KnobNode.WIDTH, KnobNode.HEIGHT)
                }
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
            // as high as the code: a knob is found by its own bounds, not the panel's
            panel.resize(panel.plan.columns * KnobNode.WIDTH, panel.lines * panel.line)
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
            if (panel.line != line) {
                panel.line = line
                panel.layoutChildren()
            }
            panel.layoutX = Math.round(if (panel.plan.beside) right - panel.width else BarRuler.LEFT).toDouble()
            panel.layoutY = Math.round(y).toDouble()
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
