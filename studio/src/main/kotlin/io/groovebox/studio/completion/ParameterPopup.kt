package io.groovebox.studio.completion

import io.groovebox.live.host.Way
import io.groovebox.studio.script.Span
import io.groovebox.studio.script.TrackSection
import javafx.application.Platform
import javafx.scene.control.Label
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyCodeCombination
import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.stage.Popup
import javafx.stage.PopupWindow
import org.fxmisc.richtext.CodeArea
import java.util.concurrent.CompletableFuture
import kotlin.jvm.optionals.getOrNull

/**
 * What the call at the caret takes, told over its line while its brackets are written in, with the
 * parameter being written the brightest. It comes with the first letter typed in a call and with Ctrl+P, follows
 * the caret from one call to the one around it, and goes when the caret leaves them all or with Escape.
 *
 * The compiler is asked once for each call, without what is in its brackets, so that the answer holds
 * for all that is written there.
 */
class ParameterPopup(private val area: CodeArea, private val spans: () -> List<Span>, private val sections: () -> List<TrackSection>, private val letterWidth: Double) {
    /** Asks what the compiler knows of the ways to call the function whose name ends at a place in a script. */
    var ways: (String, Int) -> CompletableFuture<List<Way>> = { _, _ -> CompletableFuture.completedFuture(emptyList()) }

    private val lines = VBox().apply { styleClass += "parameters" }
    private val popup = Popup().apply {
        content += lines
        isAutoFix = true
        isAutoHide = true
        isHideOnEscape = false
        // the list of completions is the one to click and to type at
        consumeAutoHidingEvents = false
    }

    // whether it follows the caret, though it may have nothing to show or wait for an answer
    private var following = false
    private var question: Pair<String, Int>? = null
    private val answers = object : LinkedHashMap<Pair<String, Int>, List<Way>>() {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<String, Int>, List<Way>>) = size > REMEMBERED
    }

    // where the bracket of the call is that Escape was pressed in
    private var refused = -1

    /** Whether it is shown. */
    val isOpen: Boolean get() = popup.isShowing

    init {
        area.addEventFilter(KeyEvent.KEY_PRESSED) { event ->
            // a filter of the same area gets what another has consumed: the Escape that closed the list
            if (event.isConsumed) return@addEventFilter
            if (OPEN.match(event)) {
                open()
                event.consume()
            } else if (event.code == KeyCode.ESCAPE && isOpen) {
                refused = CallAt.of(area.text, spans(), area.caretPosition)?.open ?: -1
                close()
                event.consume()
            }
        }
        // the area types the letter in a handler of its own, which this then finds in the text
        area.addEventHandler(KeyEvent.KEY_TYPED) { event -> if (!event.isShortcutDown) Platform.runLater { typed(event.character) } }
        area.caretPositionProperty().addListener { _ -> Platform.runLater(::follow) }
        area.focusedProperty().addListener { _, _, focused -> if (!focused) close() }
        area.addEventFilter(ScrollEvent.SCROLL) { if (isOpen) close() }
        popup.setOnAutoHide { close() }
    }

    /** Shows what the call at the caret takes, if the caret is in one. */
    fun open() {
        refused = -1
        following = true
        follow()
    }

    /** Shows nothing until a call is written in again. */
    fun close() {
        following = false
        question = null
        popup.hide()
    }

    private fun typed(letter: String) {
        if (following || letter.isEmpty()) return
        val call = CallAt.of(area.text, spans(), area.caretPosition)
        // another call may come to begin where the refused one did
        if (call == null || call.open != refused || letter == "(") refused = -1
        if (call != null && refused < 0) open()
    }

    private fun follow() {
        if (!following) return
        val text = area.text
        val call = CallAt.of(text, spans(), area.caretPosition)
        if (call == null || area.scene?.focusOwner !== area) return close()
        val asked = Suggestions.question(text, sections(), Typing(call.open, call.end, ""))
        val known = answers[asked]
        if (known != null) return show(call, known)
        popup.hide()
        if (asked == question) return
        question = asked
        ways(asked.first, asked.second).thenAccept { found ->
            Platform.runLater {
                // one that a newer question came before is told as nothing, and that is no answer
                if (found.isNotEmpty() || asked == question) answers[asked] = found
                if (asked == question) {
                    question = null
                    follow()
                }
            }
        }
    }

    private fun show(call: CallAt, ways: List<Way>) {
        val told = Hints.of(ways, call)
        val caret = area.caretBounds.getOrNull()
        if (told.isEmpty() || caret == null) return popup.hide()
        lines.style = area.scene.root.style
        lines.children.setAll(told.take(LINES).map { line(call.name, it) })
        if (told.size > LINES) lines.children += Label("+${told.size - LINES}").apply { styleClass += "parameter" }
        // it stands over the name of the call, and over the line begun when the call began on another
        val line = area.getParagraph(area.currentParagraph).text
        val began = area.caretColumn - (area.caretPosition - call.open) - call.name.length
        val column = if (began >= 0) began else line.takeWhile { it == ' ' }.length
        val x = caret.minX - (area.caretColumn - column) * letterWidth - INDENT
        // on the other side of the line than the list of completions, wherever that has its room
        val above = CompletionPopup.hasRoomBelow(caret)
        popup.anchorLocation = if (above) PopupWindow.AnchorLocation.CONTENT_BOTTOM_LEFT else PopupWindow.AnchorLocation.CONTENT_TOP_LEFT
        val y = if (above) caret.minY - GAP else caret.maxY + GAP
        if (popup.isShowing) {
            popup.anchorX = x
            popup.anchorY = y
        } else popup.show(area, x, y)
    }

    private fun line(name: String, parts: List<HintPart>) = HBox().apply {
        fun add(text: String, vararg styles: String) = children.add(Label(text).apply {
            styleClass += styles
            minWidth = Region.USE_PREF_SIZE
        })
        add("$name(", "parameter")
        parts.forEachIndexed { i, part ->
            if (i > 0) add(", ", "parameter")
            if (part.current) add(part.text, "parameter", "current") else add(part.text, "parameter")
        }
        add(")", "parameter")
    }

    companion object {
        /** The key that shows what a call takes, as in IntelliJ. */
        val OPEN = KeyCodeCombination(KeyCode.P, KeyCombination.SHORTCUT_DOWN)

        private const val LINES = 5
        private const val REMEMBERED = 16
        private const val GAP = 3.0

        // from the edge to the text
        private const val INDENT = 10.0
    }
}
