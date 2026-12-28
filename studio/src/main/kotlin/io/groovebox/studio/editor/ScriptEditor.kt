package io.groovebox.studio.editor

import io.groovebox.live.engine.Knob
import io.groovebox.live.engine.KnobTurn
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.source.Place
import io.groovebox.studio.completion.CompletionPopup
import io.groovebox.studio.completion.ParameterPopup
import io.groovebox.studio.knobs.KnobPlan
import io.groovebox.studio.knobs.KnobRack
import io.groovebox.studio.knobs.ScriptKnob
import io.groovebox.studio.knobs.ScriptKnobs
import io.groovebox.studio.score.BarRuler
import io.groovebox.studio.score.Glow
import io.groovebox.studio.score.ScoreColours
import io.groovebox.studio.score.TrackBand
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.Span
import io.groovebox.studio.script.TextTrail
import io.groovebox.studio.script.TrackSection
import io.groovebox.studio.script.TrackSections
import io.groovebox.studio.session.OpenScript
import javafx.application.Platform
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.control.Tooltip
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyCodeCombination
import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.text.Font
import javafx.scene.text.Text
import javafx.stage.Popup
import org.fxmisc.flowless.VirtualizedScrollPane
import org.fxmisc.richtext.CodeArea
import org.fxmisc.richtext.LineNumberFactory
import org.fxmisc.richtext.event.MouseOverTextEvent
import org.fxmisc.richtext.model.StyleSpans
import org.fxmisc.richtext.model.StyleSpansBuilder
import org.fxmisc.richtext.model.TwoDimensional
import java.time.Duration
import java.util.Base64
import java.util.Collections
import java.util.TreeMap
import java.util.WeakHashMap
import java.util.function.IntFunction
import kotlin.math.abs

/**
 * The code: a RichTextFX [CodeArea] with Kotlin colours, line numbers, and the diagnostics of the
 * last evaluation underlined in the text, marked in the gutter and told under the mouse. Ctrl+/
 * comments out the line or the selected lines, and takes the comments off again. While a jam plays,
 * the words its notes are written at glow as they sound. What can be written next is offered in a
 * [CompletionPopup], and what a call takes is told in a [ParameterPopup].
 *
 * It is laid out as a score: over the code of each track is room for the track's band, given with
 * [showBands], and the code under a band can be folded away; beside the code are knobs to its
 * numbers. The text stays one text through all that, so a selection, a comment or an undo may run
 * over any of it.
 *
 * The colours are worked out by [KotlinHighlighter], the places by [Marks] and the two laid
 * together by [StyleRuns]; this class only hands the result to the area.
 */
class ScriptEditor : OpenScript {
    /** The text area itself, for focus and for the shortcuts the studio puts on its scene. */
    val area: CodeArea = FoldingArea()

    /** The knobs to the numbers of the script. */
    val knobs = KnobRack { by -> area.scrollYBy(-by) }

    private val flash = CodeFlash()

    /** The area in a scroll pane with the knobs over it, to put in a window. */
    val node: Region = StackPane(VirtualizedScrollPane(area), flash.node, knobs.node)

    private var diagnostics: List<Diagnostic> = emptyList()
    private var marks: List<Mark> = emptyList()
    private var spans: List<Span> = emptyList()
    private var glows: List<Span> = emptyList()
    // the trails still followed; one nobody holds any more is let go of
    private val trails: MutableSet<TextTrail> = Collections.newSetFromMap(WeakHashMap())
    private val popup = Popup()
    private val popupText = Label()
    private val lineNumbers = LineNumberFactory.get(area)

    private var sections: List<TrackSection> = emptyList()

    /** The list of what can be written at the caret. */
    val completion = CompletionPopup(area, { spans }, { sections }, LETTER)

    /** What the call at the caret takes. */
    val parameters = ParameterPopup(area, { spans }, { sections }, LETTER).also { completion.onWritten = it::open }

    private var gains: Map<String, ScriptKnob> = emptyMap()
    private var roomForGain: Map<String, Pair<Int, String>> = emptyMap()
    private var filter: ScriptKnob? = null
    private var roomForFilter: Pair<Int, String>? = null
    // a number written by a hand on a fader does not unfold the code it is in
    private var writing = false
    private var bands: Map<String, TrackBand> = emptyMap()
    private val foldedTracks = mutableSetOf<String>()
    // what the gutter was made of, to make it again only when that changes
    private var gutterOf: List<Any>? = null
    private var lineHeight = 17.0
    // the height the knobs were last given their places by
    private var plannedFor = 0.0

    /** What the bands and the knobs are painted with. */
    var colours = ScoreColours.SCREEN
        set(value) {
            if (field === value) return
            field = value
            arrange()
        }

    /** The names of the tracks the script makes, as it stands, and of its master if it has one. */
    val tracks: Set<String> get() = sections.map { it.name }.toSet()

    /** The names of the tracks whose code is folded away. */
    val folded: Set<String> get() = foldedTracks

    init {
        area.styleClass += "script"
        // restyle on every change: a script is short, and colours that lag the typing look broken
        area.plainTextChanges().subscribe { change ->
            trails.forEach { it.edited(change.position, change.removed.length, change.inserted.length) }
            // what glows goes on glowing where it is now, but for a word that was itself changed
            val end = change.position + change.removed.length
            val by = change.inserted.length - change.removed.length
            glows = glows.mapNotNull { span ->
                if (end <= span.start) span.copy(start = span.start + by, end = span.end + by) else span.takeIf { change.position >= it.end }
            }
            restyle()
            if (writing) return@subscribe
            // code that is changed is shown, as when an undo reaches into a track folded since
            val line = area.offsetToPosition(change.position, TwoDimensional.Bias.Forward).major
            sections.filter { it.name in foldedTracks && line in it.first..it.last }.forEach { fold(it.name, false) }
        }
        area.widthProperty().addListener { _ -> Platform.runLater(::arrange) }
        area.stylesheets += rooms()
        // once the code is laid out and before it is drawn, or the knobs would trail behind it
        val place = Runnable { placeKnobs() }
        node.sceneProperty().addListener { _, before, after ->
            before?.removePostLayoutPulseListener(place)
            after?.addPostLayoutPulseListener(place)
        }
        arrange()
        area.addEventFilter(KeyEvent.KEY_PRESSED, ::indent)
        area.addEventFilter(KeyEvent.KEY_PRESSED) { event ->
            if (COMMENT.any { it.match(event) }) {
                toggleComments()
                event.consume()
            }
        }
        popupText.styleClass += "diagnostic-popup"
        popup.content += popupText
        area.mouseOverTextDelay = Duration.ofMillis(350)
        area.addEventHandler(MouseOverTextEvent.MOUSE_OVER_TEXT_BEGIN) { event ->
            val over = Marks.at(marks, event.characterIndex)
            if (over.isNotEmpty()) {
                popupText.text = over.joinToString("\n") { it.diagnostic.message }
                popup.show(area, event.screenPosition.x, event.screenPosition.y + 12)
            }
        }
        area.addEventHandler(MouseOverTextEvent.MOUSE_OVER_TEXT_END) { popup.hide() }
    }

    /** The script as it stands. */
    override var text: String
        get() = area.text
        set(value) {
            diagnostics = emptyList()
            foldedTracks.clear()
            area.replaceText(value)
            area.moveTo(0)
            area.requestFollowCaret()
            area.undoManager.forgetHistory()
        }

    /**
     * Shows [next] in the text and the gutter until the next call. They stay over later edits,
     * clamped to the text, as the last word from the compiler until it is asked again.
     */
    fun showDiagnostics(next: List<Diagnostic>) {
        diagnostics = next
        restyle()
        val wrong = marks.filter { it.error }.map { mark -> area.offsetToPosition(mark.start.coerceAtMost(area.length), TwoDimensional.Bias.Forward).major }
        sections.filter { it.name in foldedTracks && wrong.any { line -> line in it.first..it.last } }.forEach { fold(it.name, false) }
    }

    /** Puts each of [next] over the code of the track it is named by, until the next call. */
    fun showBands(next: Map<String, TrackBand>) {
        bands = next
        arrange()
    }

    /** Folds the code of [track] away under its band, or shows it again. */
    fun fold(track: String, away: Boolean) {
        val section = sections.firstOrNull { it.name == track }
        if (away) foldedTracks += track else foldedTracks -= track
        // the caret does not stay where it cannot be seen
        if (away && section != null && area.currentParagraph in section.first..section.last) {
            area.moveTo(if (section.last + 1 < area.paragraphs.size) section.last + 1 else maxOf(0, section.first - 1), 0)
        }
        arrange()
    }

    /** Folds the code of every track away, or shows it all. */
    fun foldAll(away: Boolean) = sections.forEach { fold(it.name, away) }

    /** Writes [number] where the script has the number of [knob], and leaves the caret where it was. */
    override fun write(knob: ScriptKnob, number: String) = replace(knob.start, knob.end, number)

    /** Whether the script has a number for the gain of [track], or room for one. */
    fun hasGain(track: String): Boolean = track in gains || track in roomForGain

    /** The number of the gain of [track] in the script; if there is none but [add], 1 is written for it. */
    override fun gain(track: String, add: Boolean): ScriptKnob? {
        if (add && track !in gains) roomForGain[track]?.let { (at, line) -> replace(at, at, line) }
        return gains[track]
    }

    /** Whether the script has a number for the filter over the mix, or room for one. */
    val hasFilter: Boolean get() = filter != null || roomForFilter != null

    /** The number of the filter over the mix in the script; if there is none but [add], an open one is written. */
    override fun filter(add: Boolean): ScriptKnob? {
        if (add && filter == null) roomForFilter?.let { (at, code) -> replace(at, at, code) }
        return filter
    }

    // the knobs shown do not know the gain of a track that is folded away
    override fun now(knob: ScriptKnob): ScriptKnob = when (knob.knob) {
        Knob.Gain -> gain(knob.track)
        KnobTurn.FILTER -> filter()
        else -> null
    } ?: knobs.now(knob)

    override fun endOfTurn() = area.undoManager.preventMerge()

    private fun replace(start: Int, end: Int, with: String) {
        val longer = with.length - (end - start)
        fun moved(at: Int) = if (at >= end) at + longer else minOf(at, start + with.length)
        val anchor = moved(area.anchor)
        val caret = moved(area.caretPosition)
        writing = true
        try {
            area.replaceText(start, end, with)
            area.selectRange(anchor, caret)
        } finally {
            writing = false
        }
    }

    /** Follows the text from as it stands now, so a place in it can be found after it is edited. */
    override fun trail(): TextTrail = TextTrail().also { trails += it }

    /**
     * Lights up the places in [next], as [trail] says they are now, until the next call. It is
     * called on every frame, and only the words that changed are styled again. The number of [fader],
     * the one in hand on the pads, is lit as the number of a knob is.
     */
    fun glow(next: Map<Place, Glow>, trail: TextTrail?, fader: ScriptKnob? = null) {
        val sounding = if (trail == null) emptyList() else next.entries.sortedBy { it.value }.mapNotNull { (place, glow) ->
            trail.now(place)?.let { Span(it.start, it.end, glow.style) }
        }
        // and the number of the knob in hand
        val lit = sounding + listOfNotNull((knobs.pointedAt ?: fader)?.let { Span(it.start, it.end, TURNED) })
        if (lit == glows) return
        val changed = (lit - glows.toSet()) + (glows - lit.toSet())
        glows = lit
        val runs = StyleRuns.of(area.length, spans, marks, glows)
        for (span in changed) {
            val end = span.end.coerceAtMost(area.length)
            if (span.start < end) area.setStyleSpans(span.start, spans(StyleRuns.part(runs, span.start, end)))
        }
    }

    /**
     * Lights up the lines at [places], of a script that has just begun to be heard, for a moment, where
     * [trail] says they are now. A track folded away has its band lit for the lines that do not show.
     */
    fun flash(places: List<Place>, trail: TextTrail) = flash.start(places, trail, colours)

    private fun restyle() {
        val text = area.text
        marks = Marks.place(text, diagnostics)
        spans = KotlinHighlighter.spans(text)
        // line by line, and only those that look otherwise now: a line given its styles is made and
        // laid out again, and a number turned by a knob changes one of them on every frame
        val runs = StyleRuns.of(text.length, spans, marks, glows)
        var start = 0
        for (line in 0 until area.paragraphs.size) {
            val end = start + area.getParagraphLength(line)
            if (start < end) {
                val wanted = StyleRuns.part(runs, start, end)
                val now = area.getStyleSpans(line).filter { it.length > 0 }.map { StyleRun(it.length, it.style.toSet()) }
                if (now != wanted) area.setStyleSpans(line, 0, spans(wanted))
            }
            start = end + 1
        }
        sections = TrackSections.of(text, spans)
        filter = ScriptKnobs.filter(text, spans, sections)
        roomForFilter = if (filter == null) ScriptKnobs.roomForFilter(text, spans, sections) else null
        gains = sections.filterNot { it.master }.mapNotNull { ScriptKnobs.gain(text, spans, it) }.associateBy { it.track }
        roomForGain = sections.filter { !it.master && it.name !in gains }
            .mapNotNull { section -> ScriptKnobs.roomForGain(text, spans, section)?.let { section.name to it } }.toMap()
        arrange()
    }

    /**
     * Makes the room the score needs in the text: over a track for its band, and after its code for
     * the knobs that hang over; and hides the code that is folded away. All of it is styles of the
     * paragraphs, which are no part of the text and of no undo.
     */
    private fun arrange() {
        val styles = HashMap<Int, List<String>>()
        val racks = LinkedHashMap<TrackSection, Pair<List<ScriptKnob>, KnobPlan>>()
        val over = HashMap<Int, TrackBand>()
        // the knobs beside the code of a section, with room under it for what of them hangs over
        fun stand(section: TrackSection, found: List<ScriptKnob>) {
            if (found.isEmpty() || area.width <= 0) return
            val lengths = (section.first..section.last).map { area.getParagraphLength(it) }
            val at = found.map { area.offsetToPosition(it.start, TwoDimensional.Bias.Forward).major - section.first }
            val plan = KnobPlan.of(at, lengths, area.width - BarRuler.LEFT - EDGE, lineHeight, LETTER)
            racks[section] = found to plan
            if (plan.room > 0) styles[section.last] = styles[section.last].orEmpty() + "$ROOM${plan.room}"
        }
        for (section in sections) {
            val band = bands[section.name] ?: continue
            over[section.first] = band
            band.folded = section.name in foldedTracks
            if (band.folded) {
                styles[section.first] = listOf(style(band), FOLDED)
                for (line in section.first + 1..section.last) styles[line] = listOf(COLLAPSED)
                continue
            }
            styles[section.first] = listOf(style(band))
            stand(section, ScriptKnobs.of(area.text, spans, section))
        }
        ScriptKnobs.loose(area.text, spans, sections).forEach(::stand)
        for (line in 0 until area.paragraphs.size) {
            val wanted = styles[line].orEmpty()
            if (area.getParagraph(line).paragraphStyle.toList() != wanted) area.setParagraphStyle(line, wanted)
        }
        val byLine = Marks.byLine(marks)
        val made = listOf(byLine, over, bands.values.filter { it.folded }, bands.values.filter { it.rolled })
        if (made != gutterOf) {
            gutterOf = made
            // a new factory makes the area draw every gutter again, with the marks where they now are
            area.paragraphGraphicFactory = gutter(byLine, over)
        }
        knobs.show(racks, colours)
    }

    private fun style(band: TrackBand) = if (band.rolled) BAND else STRIP

    private fun placeKnobs() {
        val shown = area.visibleParagraphs.size
        if (shown == 0) return
        // where each line in sight is, by its number: the top of its text, under the band if it has one
        val tops = TreeMap<Int, Double>()
        // the first in sight may be scrolled half away, and its top is only where it is cut off, so it is
        // told from the next one's; and the caret, as it blinks, makes its line a pixel higher
        val unsure = setOf(area.visibleParToAllParIndex(0), area.currentParagraph)
        for (i in 0 until shown) {
            val line = area.visibleParToAllParIndex(i)
            val styles = area.getParagraph(line).paragraphStyle
            if (COLLAPSED in styles) continue
            val whole = i > 0 || shown == 1
            val top = knobs.node.screenToLocal(area.getVisibleParagraphBoundsOnScreen(if (whole) i else 1)) ?: continue
            tops[line] = if (whole) top.minY + (BANDS.entries.firstOrNull { it.key in styles }?.value ?: 0.0)
                else top.minY - lineHeight - (styles.firstOrNull { it.startsWith(ROOM) }?.removePrefix(ROOM)?.toDouble() ?: 0.0)
        }
        val plain = tops.keys.firstOrNull { it !in unsure && it + 1 !in unsure && it + 1 in tops && area.getParagraph(it).paragraphStyle.isEmpty() && area.getParagraph(it + 1).paragraphStyle.isEmpty() }
        if (plain != null) lineHeight = tops.getValue(plain + 1) - tops.getValue(plain)
        if (abs(lineHeight - plannedFor) > 0.01) {
            plannedFor = lineHeight
            Platform.runLater(::arrange)
        }
        knobs.place(lineHeight, area.width - EDGE) { first, lines ->
            val seen = (first until first + lines).filter { it in tops }
            (seen.firstOrNull { it != area.currentParagraph } ?: seen.firstOrNull())?.let { tops.getValue(it) - (it - first) * lineHeight }
        }
        placeFlash(tops)
        for (band in bands.values) {
            // as wide as the ruler, the scroll bar with it, or the bars of one would not be under the other's
            band.resize(knobs.node.width, band.tall)
        }
    }

    // the light is placed with the knobs, as the code under it may be scrolled or typed in meanwhile
    private fun placeFlash(tops: Map<Int, Double>) {
        val trail = flash.trail ?: return
        fun line(at: Int) = area.offsetToPosition(at.coerceAtMost(area.length), TwoDimensional.Bias.Forward).major
        val lines = flash.places.mapNotNull(trail::now).flatMap { line(it.start)..line(it.end) }.toSet()
        val rows = lines.mapNotNull { line ->
            val folded = sections.firstOrNull { it.name in foldedTracks && it.name in bands && line in it.first..it.last }
            val top = tops[folded?.first ?: line] ?: return@mapNotNull null
            if (folded == null) return@mapNotNull Lit(top, lineHeight)
            val tall = bands.getValue(folded.name).tall
            Lit(top - tall, tall, band = true)
        }
        flash.place(CodeFlash.joined(rows.distinct()))
    }

    private fun spans(runs: List<StyleRun>): StyleSpans<Collection<String>> {
        val builder = StyleSpansBuilder<Collection<String>>()
        runs.forEach { builder.add(it.styles, it.length) }
        return builder.create()
    }

    // the line number, then a dot for an error or a warning on that line, its messages on hover; and
    // over the line that begins a track its band, which so moves with the code by itself
    private fun gutter(byLine: Map<Int, List<Mark>>, over: Map<Int, TrackBand>) = IntFunction<Node> { line ->
        val mark = Region()
        mark.styleClass += "gutter-mark"
        byLine[line]?.let { on ->
            mark.styleClass += if (on.first().error) StyleRuns.ERROR else StyleRuns.WARNING
            Tooltip.install(mark, Tooltip(on.joinToString("\n") { it.diagnostic.message }))
        }
        val number = HBox(lineNumbers.apply(line), mark).apply {
            alignment = Pos.CENTER_RIGHT
            styleClass += "gutter"
        }
        Gutter(number, over[line])
    }

    // the area holds it in place while a long line is scrolled sideways, and the line goes under it
    private class Gutter(private val number: Region, private val band: TrackBand?) : Pane(number) {
        init {
            styleClass += "margin"
            if (band != null) {
                // beyond the gutter, over the whole width of the code, which is none of the gutter's own
                band.isManaged = false
                band.layoutX = 0.0
                band.layoutY = 0.0
                children += band
                number.isVisible = !band.folded
            }
        }

        override fun computePrefWidth(height: Double) = BarRuler.LEFT

        override fun layoutChildren() =
            number.resizeRelocate(0.0, band?.tall ?: 0.0, BarRuler.LEFT, number.prefHeight(-1.0))
    }

    // the caret goes round paragraphs folded away once the area is told that there may be some
    private class FoldingArea : CodeArea() {
        init {
            foldCheck = true
        }
    }

    /** Comments out the lines of the selection, or the caret's, or takes their comments off: one undo. */
    fun toggleComments() {
        val selection = area.selection
        val edit = LineComments.toggle(area.text, selection.start, selection.end)
        area.replaceText(edit.start, edit.end, edit.replacement)
        area.selectRange(edit.anchor, edit.caret)
        area.requestFollowCaret()
    }

    /** Shows the code of the track [name] and scrolls to it, if the script makes it by name; the caret stays. */
    fun reveal(name: String) {
        val section = sections.firstOrNull { it.name == name } ?: return
        if (name in foldedTracks) fold(name, false)
        area.showParagraphAtTop(section.first)
    }

    // Tab puts in four spaces, and Enter keeps the indent of the line it breaks
    private fun indent(event: KeyEvent) {
        // a filter of the same area gets what another has consumed: the key that picked a completion
        if (event.isConsumed || event.isShortcutDown || event.isAltDown) return
        when (event.code) {
            KeyCode.TAB -> if (!event.isShiftDown) {
                put("    ")
                event.consume()
            }
            KeyCode.ENTER -> if (!event.isShiftDown) {
                val line = area.getParagraph(area.currentParagraph).text
                val caret = area.caretColumn
                var indent = line.takeWhile { it == ' ' || it == '\t' }
                if (indent.length > caret) indent = indent.substring(0, caret)
                if (line.substring(0, caret).trimEnd().endsWith("{")) indent += "    "
                put("\n" + indent)
                event.consume()
            }
            else -> {}
        }
    }

    // the area shows the caret after a key of its own, and these two it never gets
    private fun put(text: String) {
        area.replaceSelection(text)
        area.requestFollowCaret()
    }

    internal companion object {
        /** The CSS class of the number of the knob in hand. */
        const val TURNED = "turned"

        // the styles of the paragraphs: one with a band over it, or a band without its notes, that one with its code folded away,
        // one folded away, which the area knows by this name, and one with so much room after it
        const val BAND = "banded"
        const val STRIP = "stripped"
        val BANDS = mapOf(BAND to TrackBand.HEIGHT, STRIP to TrackBand.STRIP)
        const val FOLDED = "folded"
        const val COLLAPSED = "collapse"
        const val ROOM = "room-"
        const val MOST_ROOM = 640

        // from the last knob to the edge, and the width of a letter of the code
        const val EDGE = 8.0
        val LETTER = Text("0".repeat(100)).apply { font = Font.font("Consolas", 14.0) }.layoutBounds.width / 100

        // the room, as a stylesheet made here rather than written out for every height there may be
        fun rooms(): String {
            val css = buildString {
                val rooms = KnobPlan.ROOM_STEP..MOST_ROOM step KnobPlan.ROOM_STEP
                for (room in rooms) append(".code-area .$ROOM$room { -fx-padding: 0 0 $room 0; }\n")
                for ((style, height) in BANDS) {
                    val band = height.toInt()
                    append(".code-area .$style { -fx-padding: $band 0 0 0; }\n")
                    append(".code-area .$style.$FOLDED { -fx-padding: $band 0 -17 0; }\n")
                    for (room in rooms) append(".code-area .$style.$ROOM$room { -fx-padding: $band 0 $room 0; }\n")
                }
            }
            return "data:text/css;base64," + Base64.getEncoder().encodeToString(css.toByteArray())
        }

        // the slash of the main keys and of the keypad, as IntelliJ takes both
        private val COMMENT = listOf(
            KeyCodeCombination(KeyCode.SLASH, KeyCombination.SHORTCUT_DOWN),
            KeyCodeCombination(KeyCode.DIVIDE, KeyCombination.SHORTCUT_DOWN),
        )
    }
}
