package io.groovebox.studio

import io.groovebox.live.host.Diagnostic
import io.groovebox.live.source.Place
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.control.Tooltip
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyCodeCombination
import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Region
import javafx.stage.Popup
import org.fxmisc.flowless.VirtualizedScrollPane
import org.fxmisc.richtext.CodeArea
import org.fxmisc.richtext.LineNumberFactory
import org.fxmisc.richtext.event.MouseOverTextEvent
import org.fxmisc.richtext.model.StyleSpans
import org.fxmisc.richtext.model.StyleSpansBuilder
import java.time.Duration
import java.util.Collections
import java.util.WeakHashMap
import java.util.function.IntFunction

/**
 * The code: a RichTextFX [CodeArea] with Kotlin colours, line numbers, and the diagnostics of the
 * last evaluation underlined in the text, marked in the gutter and told under the mouse. Ctrl+/
 * comments out the line or the selected lines, and takes the comments off again. While a jam plays,
 * the words its notes are written at glow as they sound.
 *
 * The colours are worked out by [KotlinHighlighter], the places by [Marks] and the two laid
 * together by [StyleRuns]; this class only hands the result to the area.
 */
class ScriptEditor {
    /** The text area itself, for focus and for the shortcuts the studio puts on its scene. */
    val area = CodeArea()

    /** The area in a scroll pane, to put in a window. */
    val node: Node = VirtualizedScrollPane(area)

    private var diagnostics: List<Diagnostic> = emptyList()
    private var marks: List<Mark> = emptyList()
    private var spans: List<Span> = emptyList()
    private var glows: List<Span> = emptyList()
    // the trails still followed; one nobody holds any more is let go of
    private val trails: MutableSet<TextTrail> = Collections.newSetFromMap(WeakHashMap())
    private val popup = Popup()
    private val popupText = Label()
    private val lineNumbers = LineNumberFactory.get(area)

    init {
        area.styleClass += "script"
        area.paragraphGraphicFactory = gutter(emptyMap())
        // restyle on every change: a script is short, and colours that lag the typing look broken
        area.plainTextChanges().subscribe { change ->
            trails.forEach { it.edited(change.position, change.removed.length, change.inserted.length) }
            restyle()
        }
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
    var text: String
        get() = area.text
        set(value) {
            diagnostics = emptyList()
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
    }

    /** Follows the text from as it stands now, so a place in it can be found after it is edited. */
    fun trail(): TextTrail = TextTrail().also { trails += it }

    /**
     * Lights up the places in [next], as [trail] says they are now, until the next call. It is
     * called on every frame, and only the words that changed are styled again.
     */
    fun glow(next: Map<Place, Glow>, trail: TextTrail?) {
        val lit = if (trail == null) emptyList() else next.entries.sortedBy { it.value }.mapNotNull { (place, glow) ->
            trail.now(place)?.let { Span(it.start, it.end, glow.style) }
        }
        if (lit == glows) return
        val changed = (lit - glows.toSet()) + (glows - lit.toSet())
        glows = lit
        val runs = StyleRuns.of(area.length, spans, marks, glows)
        for (span in changed) {
            val end = span.end.coerceAtMost(area.length)
            if (span.start < end) area.setStyleSpans(span.start, spans(StyleRuns.part(runs, span.start, end)))
        }
    }

    private fun restyle() {
        val text = area.text
        marks = Marks.place(text, diagnostics)
        spans = KotlinHighlighter.spans(text)
        // what glowed is where the text was; the next frame lights it where it is now
        glows = emptyList()
        area.setStyleSpans(0, spans(StyleRuns.of(text.length, spans, marks)))
        // a new factory makes the area draw every gutter again, with the marks where they now are
        area.paragraphGraphicFactory = gutter(Marks.byLine(marks))
    }

    private fun spans(runs: List<StyleRun>): StyleSpans<Collection<String>> {
        val builder = StyleSpansBuilder<Collection<String>>()
        runs.forEach { builder.add(it.styles, it.length) }
        return builder.create()
    }

    // the line number, then a dot for an error or a warning on that line, its messages on hover
    private fun gutter(byLine: Map<Int, List<Mark>>) = IntFunction<Node> { line ->
        val mark = Region()
        mark.styleClass += "gutter-mark"
        byLine[line]?.let { on ->
            mark.styleClass += if (on.first().error) StyleRuns.ERROR else StyleRuns.WARNING
            Tooltip.install(mark, Tooltip(on.joinToString("\n") { it.diagnostic.message }))
        }
        HBox(lineNumbers.apply(line), mark).apply {
            alignment = Pos.CENTER_LEFT
            styleClass += "gutter"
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

    // Tab puts in four spaces, and Enter keeps the indent of the line it breaks
    private fun indent(event: KeyEvent) {
        if (event.isShortcutDown || event.isAltDown) return
        when (event.code) {
            KeyCode.TAB -> if (!event.isShiftDown) {
                area.replaceSelection("    ")
                event.consume()
            }
            KeyCode.ENTER -> if (!event.isShiftDown) {
                val line = area.getParagraph(area.currentParagraph).text
                val caret = area.caretColumn
                var indent = line.takeWhile { it == ' ' || it == '\t' }
                if (indent.length > caret) indent = indent.substring(0, caret)
                if (line.substring(0, caret).trimEnd().endsWith("{")) indent += "    "
                area.replaceSelection("\n" + indent)
                event.consume()
            }
            else -> {}
        }
    }

    private companion object {
        // the slash of the main keys and of the keypad, as IntelliJ takes both
        val COMMENT = listOf(
            KeyCodeCombination(KeyCode.SLASH, KeyCombination.SHORTCUT_DOWN),
            KeyCodeCombination(KeyCode.DIVIDE, KeyCombination.SHORTCUT_DOWN),
        )
    }
}
