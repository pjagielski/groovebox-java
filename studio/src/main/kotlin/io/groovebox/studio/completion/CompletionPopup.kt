package io.groovebox.studio.completion

import io.groovebox.live.host.Suggestion
import io.groovebox.studio.script.Span
import io.groovebox.studio.script.TrackSection
import javafx.application.Platform
import javafx.geometry.Bounds
import javafx.geometry.Pos
import javafx.scene.control.Label
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyCodeCombination
import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.stage.Popup
import javafx.stage.PopupWindow
import javafx.stage.Screen
import org.fxmisc.richtext.CodeArea
import java.util.concurrent.CompletableFuture
import kotlin.jvm.optionals.getOrNull

/**
 * The list of what can be written at the caret. It opens after a dot, in a string that names a synth, a
 * sound, an effect or a param, and with Ctrl+Space anywhere; it narrows as the word is typed, without
 * asking the compiler again, and closes when the caret leaves the word. Up and Down pick, Enter or
 * Tab writes what is picked, Escape closes it until the next word.
 *
 * It never takes the focus: the keys are the code's, and it only takes those it has a use for while
 * it is open.
 */
class CompletionPopup(private val area: CodeArea, private val spans: () -> List<Span>, private val sections: () -> List<TrackSection>, private val letterWidth: Double) {
    /** Asks what the compiler knows of at a place in a script. */
    var suggest: (String, Int) -> CompletableFuture<List<Suggestion>> = { _, _ -> CompletableFuture.completedFuture(emptyList()) }

    /** The names there are for what a string names, in a script that takes recordings from these folders. */
    var names: (Named, List<String>) -> List<String> = { _, _ -> emptyList() }

    /** Told when a name that was picked is written, brackets and all. */
    var onWritten: () -> Unit = {}

    private val list = VBox().apply { styleClass += "completion" }
    private val popup = Popup().apply {
        content += list
        isAutoFix = false
        isAutoHide = true
        isHideOnEscape = false
    }

    // the word it is open for, or waits for an answer about, and what the answer was
    private var typing: Typing? = null
    private var offers: List<Offer>? = null
    private var matching: List<Offer> = emptyList()
    private var picked = 0
    private var top = 0
    private var questions = 0

    // where the word begins that Escape was pressed in
    private var refused = -1

    /** Whether the list is shown. */
    val isOpen: Boolean get() = popup.isShowing

    init {
        area.addEventFilter(KeyEvent.KEY_PRESSED, ::pressed)
        area.addEventFilter(KeyEvent.KEY_TYPED) { event ->
            if (event.isControlDown && event.character == " ") event.consume()
            val line = area.getParagraph(area.currentParagraph).text
            if (area.selection.length == 0 && Suggestions.isThere(line, area.caretColumn, event.character)) {
                area.moveTo(area.caretPosition + 1)
                event.consume()
            }
        }
        // the area types the letter in a handler of its own, which this then finds in the text
        area.addEventHandler(KeyEvent.KEY_TYPED) { event -> if (!event.isShortcutDown) Platform.runLater { typed(event.character) } }
        area.caretPositionProperty().addListener { _ -> Platform.runLater(::follow) }
        area.focusedProperty().addListener { _, _, focused -> if (!focused) close() }
        // by the wheel or its bar, which a click elsewhere hides it for: the area's own word on where it is
        // scrolled to is an estimate, which changes with every letter
        area.addEventFilter(ScrollEvent.SCROLL) { if (isOpen) close() }
        popup.setOnAutoHide { close() }
        list.setOnScroll { event ->
            top = (top - event.deltaY.compareTo(0.0)).coerceIn(0, maxOf(0, matching.size - ROWS))
            fill()
        }
    }

    /** Opens the list for the word at the caret, or for a new one there. */
    fun open() {
        val text = area.text
        val now = Typing.at(text, spans(), area.caretPosition) ?: return
        if (isOpen && now.start == typing?.start) return
        close()
        typing = now
        refused = -1
        if (now.named != null) {
            answered(names(now.named, Suggestions.folders(text, spans())).map { Offer(Suggestion(it)) })
            return
        }
        val question = ++questions
        val (asked, at) = Suggestions.question(text, sections(), now)
        suggest(asked, at).thenAccept { found ->
            Platform.runLater { if (question == questions && typing != null) answered(Suggestions.rank(found, text)) }
        }
    }

    /** Closes the list, or stops waiting for one. */
    fun close() {
        questions++
        typing = null
        offers = null
        popup.hide()
    }

    private fun answered(found: List<Offer>) {
        offers = found
        follow()
    }

    private fun typed(letter: String) {
        // a list still open for the word before the dot is done with first
        follow()
        if (typing != null || letter.isEmpty()) return
        val text = area.text
        val now = Typing.at(text, spans(), area.caretPosition) ?: return
        if (now.start == refused) return
        val named = now.named != null && (letter == "\"" || now.typed.isNotEmpty())
        val dotted = now.named == null && (letter == "." || now.typed.isNotEmpty()) && Typing.followsADot(text, now.start)
        if (named || dotted) open()
    }

    // the caret moved or an answer came: the list is for the word as it is now
    private fun follow() {
        if (typing == null && refused < 0) return
        val now = Typing.at(area.text, spans(), area.caretPosition)
        // another word may come to begin at the same place
        if (now?.start != refused) refused = -1
        val before = typing ?: return
        if (now == null || now.start != before.start || now.named != before.named || !area.isFocused) return close()
        typing = now
        val all = offers ?: return
        val next = Suggestions.matching(all, now.typed)
        // nothing to pick, or it is written already and Enter should break the line
        if (next.isEmpty() || next.size == 1 && next[0].suggestion.let { it.name == now.typed && !it.parameter }) return popup.hide()
        if (next != matching || !isOpen) {
            matching = next
            picked = 0
            top = 0
        }
        // a popup is a window of its own, which knows nothing of the colours set on the studio's root
        if (!isOpen) list.style = area.scene.root.style + " -fx-text-background-color: -look-screen-text;"
        fill()
        if (!isOpen) show(now)
    }

    private fun show(at: Typing) {
        val caret = area.caretBounds.getOrNull() ?: return
        val x = caret.minX - at.typed.length * letterWidth - INDENT
        if (hasRoomBelow(caret)) {
            popup.anchorLocation = PopupWindow.AnchorLocation.CONTENT_TOP_LEFT
            popup.show(area, x, caret.maxY + GAP)
        } else {
            popup.anchorLocation = PopupWindow.AnchorLocation.CONTENT_BOTTOM_LEFT
            popup.show(area, x, caret.minY - GAP)
        }
    }

    private fun pressed(event: KeyEvent) {
        if (OPEN.match(event)) {
            open()
            event.consume()
            return
        }
        if (!isOpen || event.isShortcutDown || event.isAltDown || event.isShiftDown) return
        when (event.code) {
            KeyCode.UP -> pick(if (picked == 0) matching.size - 1 else picked - 1)
            KeyCode.DOWN -> pick(if (picked == matching.size - 1) 0 else picked + 1)
            KeyCode.PAGE_UP -> pick(maxOf(0, picked - ROWS))
            KeyCode.PAGE_DOWN -> pick(minOf(matching.size - 1, picked + ROWS))
            KeyCode.ENTER, KeyCode.TAB -> write(matching[picked])
            KeyCode.ESCAPE -> {
                refused = typing?.start ?: -1
                close()
            }
            else -> return
        }
        event.consume()
    }

    private fun pick(row: Int) {
        picked = row
        top = top.coerceIn(maxOf(0, picked - ROWS + 1), picked)
        fill()
    }

    private fun write(offer: Offer) {
        val at = Typing.at(area.text, spans(), area.caretPosition) ?: return close()
        val completed = offer.completing(area.text, at)
        close()
        area.replaceText(at.start, at.end, completed.text)
        area.moveTo(at.start + completed.caret)
        area.requestFollowCaret()
        onWritten()
        // a name goes on to be asked for where it is the first thing to write
        if (at.named == null && Typing.at(area.text, spans(), area.caretPosition)?.named != null) open()
    }

    private fun fill() {
        list.children.setAll(matching.drop(top).take(ROWS).mapIndexed { i, offer -> row(offer, top + i) })
    }

    private fun row(offer: Offer, index: Int): Region {
        val name = Label(offer.suggestion.name).apply {
            styleClass += "completion-name"
            minWidth = Region.USE_PREF_SIZE
        }
        val more = if (offer.more > 0) "  +${offer.more}" else ""
        val signature = Label(offer.suggestion.signature + more).apply { styleClass += "completion-signature" }
        HBox.setHgrow(signature, Priority.ALWAYS)
        signature.maxWidth = Double.MAX_VALUE
        val type = Label(offer.suggestion.type).apply {
            styleClass += "completion-signature"
            minWidth = Region.USE_PREF_SIZE
        }
        return HBox(8.0, name, signature, type).apply {
            styleClass += "completion-row"
            if (index == picked) styleClass += "picked"
            alignment = Pos.CENTER_LEFT
            minHeight = ROW
            maxHeight = ROW
            // names alone need no room for how they are called
            prefWidth = if (typing?.named != null) NARROW else WIDE
            setOnMousePressed { write(offer) }
        }
    }

    companion object {
        /** The key that opens the list, as in every editor. */
        val OPEN = KeyCodeCombination(KeyCode.SPACE, KeyCombination.CONTROL_DOWN)

        /** Whether the list opens under the line [caret] is in, and not over it. */
        fun hasRoomBelow(caret: Bounds): Boolean {
            val room = Screen.getScreensForRectangle(caret.minX, caret.minY, 1.0, 1.0).firstOrNull()?.visualBounds?.maxY ?: Double.MAX_VALUE
            return caret.maxY + GAP + ROWS * ROW + 2 * EDGE <= room
        }

        private const val ROWS = 10
        private const val ROW = 23.0
        private const val EDGE = 5.0
        private const val GAP = 3.0

        // from the edge of the list to its names, which so stand under the word
        private const val INDENT = 14.0
        private const val WIDE = 520.0
        private const val NARROW = 220.0
    }
}
