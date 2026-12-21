package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.live.LiveJam
import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.engine.GrooveboxLiveEngine
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.FakeScriptHost
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.host.ScriptHost
import io.groovebox.ui.EngineView
import io.groovebox.ui.Look
import io.groovebox.ui.MasterFilter
import io.groovebox.ui.ScopeView
import javafx.animation.AnimationTimer
import javafx.application.Application
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.SplitPane
import javafx.scene.control.Tooltip
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyCodeCombination
import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import javafx.stage.Stage
import java.io.IOException
import java.nio.file.Path

/**
 * The live-coding studio: a script on the left, the box's master scope and engine page on the
 * right, a transport bar above and a status line below. Ctrl+Enter evaluates the script and the
 * engine plays the jam it makes from the next loop; Ctrl+Shift+Enter plays it at once.
 *
 * Scripts are compiled by the Kotlin compiler in this JVM and played by the groovebox's engine.
 * With `--fake` it runs on their fakes instead, as the pictures for the docs are taken: the host
 * reports an error wherever the word `error` is, and the engine plays nothing but keeps time.
 */
class Studio : Application() {
    private lateinit var engine: LiveEngine
    private lateinit var host: ScriptHost
    // only the fake engine needs the frames to keep its time; the real one keeps its own
    private var clock: FakeEngineClock? = null

    private val editor = ScriptEditor()
    private val scope = ScopeView(VIEW_WIDTH, VIEW_HEIGHT)
    private lateinit var engineView: EngineView
    private val play = Button("Play")
    private val stop = Button("Stop")
    private val bpm = Label(Readouts.bpm(120.0))
    private val barAndBeat = Label(Readouts.barAndBeat(null))
    private val status = Label("Ctrl+Enter plays the script from the next loop, Ctrl+Shift+Enter at once")
    private val fileLabel = Label()
    private lateinit var stage: Stage
    private var file: Path? = null
    private var savedText = ""
    private var jamBpm = 120.0
    private var observed: AudioEngine.LiveSession? = null
    private var evaluations = 0

    override fun start(stage: Stage) {
        this.stage = stage
        val fake = FAKE in parameters.unnamed
        if (fake) {
            val fakeEngine = FakeLiveEngine()
            engine = fakeEngine
            clock = FakeEngineClock(fakeEngine)
            host = FakeScriptHost()
        } else {
            // the device opened while the window does, so Play is heard at once; Play says so if it cannot be
            engine = GrooveboxLiveEngine().also { runCatching { it.warm() } }
            // warms the compiler up at once, while the window opens, so the first Ctrl+Enter is quick
            host = KotlinScriptHost()
        }
        engineView = EngineView(VIEW_WIDTH, VIEW_HEIGHT, engine.engineSource, NoMasterFilter, {}, {})
        val root = BorderPane(SplitPane(editor.node, views()), transportBar(), null, statusLine(), null)
        root.styleClass += "studio"
        root.style = palette()
        val scene = Scene(root, 1500.0, 820.0)
        scene.stylesheets += Studio::class.java.getResource("studio.css")!!.toExternalForm()
        scene.addEventFilter(KeyEvent.KEY_PRESSED, ::shortcut)
        stage.scene = scene
        stage.minWidth = 900.0
        stage.minHeight = 600.0

        val path = parameters.unnamed.firstOrNull { it != FAKE }?.let { Path.of(it) }
        if (path != null) open(path) else show(ScriptFiles.sample(), null)
        editor.area.textProperty().addListener { _, _, _ -> title() }
        stage.setOnCloseRequest { close() }
        stage.show()
        editor.area.requestFocus()
        // evaluate once at the start, so the engine page shows the script's tracks before Play
        evaluate(takeNow = false)
        timer.start()
    }

    // the box's colours as looked-up colours, so studio.css paints with Look rather than copies of it
    private fun palette() = listOf(
        "body" to Look.BODY, "body-edge" to Look.BODY_EDGE, "room" to Look.ROOM, "ink" to Look.INK,
        "quiet-ink" to Look.QUIET_INK, "screen" to Look.SCREEN, "screen-row" to Look.SCREEN_ROW,
        "screen-text" to Look.SCREEN_TEXT, "screen-dim" to Look.SCREEN_DIM, "cell-on" to Look.CELL_ON,
        "playhead" to Look.PLAYHEAD,
    ).joinToString(" ") { (name, colour) -> "-look-$name: ${Look.web(colour)};" } +
        " -look-play: ${Look.PLAY}; -look-pad-hit: ${Look.PAD_HIT}; -look-pad-strong: ${Look.PAD_STRONG};"

    private fun views(): Node {
        val views = VBox(8.0, scope.node(), engineView.node())
        views.padding = Insets(8.0)
        views.styleClass += "views"
        views.minWidth = VIEW_WIDTH + 16
        views.maxWidth = VIEW_WIDTH + 16
        SplitPane.setResizableWithParent(views, false)
        return views
    }

    private fun transportBar(): Node {
        play.id = "studio-play"
        play.tooltip = Tooltip("Play the jam from its first beat")
        play.setOnAction { engine.play() }
        stop.id = "studio-stop"
        stop.tooltip = Tooltip("Stop; the jam stays, to play again")
        stop.setOnAction { engine.stop() }
        bpm.styleClass += "readout"
        barAndBeat.styleClass += "readout"
        val evaluate = Button("Evaluate").apply {
            tooltip = Tooltip("Play the script from the next loop (Ctrl+Enter)")
            setOnAction { evaluate(takeNow = false) }
        }
        val takeNow = Button("Take now").apply {
            tooltip = Tooltip("Play the script at once (Ctrl+Shift+Enter)")
            setOnAction { evaluate(takeNow = true) }
        }
        val open = Button("Open").apply {
            tooltip = Tooltip("Open a script (Ctrl+O)")
            setOnAction { chooseAndOpen() }
        }
        val save = Button("Save").apply {
            tooltip = Tooltip("Save the script (Ctrl+S, Ctrl+Shift+S to save as)")
            setOnAction { save(saveAs = false) }
        }
        val gap = Region()
        HBox.setHgrow(gap, Priority.ALWAYS)
        val bar = HBox(8.0, play, stop, bpm, barAndBeat, gap, evaluate, takeNow, open, save)
        bar.alignment = Pos.CENTER_LEFT
        bar.padding = Insets(8.0, 12.0, 8.0, 12.0)
        bar.styleClass += "transport"
        return bar
    }

    private fun statusLine(): Node {
        status.styleClass += "status"
        status.maxWidth = Double.MAX_VALUE
        HBox.setHgrow(status, Priority.ALWAYS)
        fileLabel.styleClass += "status"
        val line = HBox(12.0, status, fileLabel)
        line.alignment = Pos.CENTER_LEFT
        line.padding = Insets(4.0, 12.0, 4.0, 12.0)
        line.styleClass += "status-line"
        return line
    }

    private fun shortcut(event: KeyEvent) {
        val action: (() -> Unit)? = when {
            TAKE_NOW.match(event) -> { { evaluate(takeNow = true) } }
            EVALUATE.match(event) -> { { evaluate(takeNow = false) } }
            OPEN.match(event) -> ::chooseAndOpen
            SAVE_AS.match(event) -> { { save(saveAs = true) } }
            SAVE.match(event) -> { { save(saveAs = false) } }
            else -> null
        }
        if (action != null) {
            event.consume()
            action()
        }
    }

    private fun evaluate(takeNow: Boolean) {
        val evaluation = ++evaluations
        status.text = "Evaluating…"
        host.evaluate(editor.text).thenAccept { result ->
            Platform.runLater { evaluated(result, takeNow, evaluation) }
        }
    }

    private fun evaluated(evaluated: Evaluation, takeNow: Boolean, evaluation: Int) {
        // the host supersedes old requests itself; this only keeps a late answer off the screen
        if (evaluation != evaluations || evaluated is Evaluation.Superseded) return
        val result = published(evaluated, engine::publish)
        when (result) {
            is Evaluation.Success -> {
                if (takeNow) engine.takeNow()
                jamBpm = result.jam.bpm
                editor.showDiagnostics(result.warnings)
                status.styleClass -= "failed"
            }
            is Evaluation.Failure -> {
                editor.showDiagnostics(result.diagnostics)
                if ("failed" !in status.styleClass) status.styleClass += "failed"
            }
            Evaluation.Superseded -> {}
        }
        status.text = Readouts.status(result, takeNow)
    }

    private val timer = object : AnimationTimer() {
        override fun handle(now: Long) {
            clock?.tick(now)
            val live = engine.live()
            if (live !== observed) {
                observed = live
                scope.observe(live)
                engineView.observe(live)
            }
            val position = engine.position()
            val beat = position?.beat() ?: -1.0
            scope.refresh(beat)
            engineView.refresh(now, beat, live?.diagnostics())
            barAndBeat.text = Readouts.barAndBeat(position)
            bpm.text = Readouts.bpm(position?.bpm() ?: jamBpm)
            play.isDisable = engine.playing
            stop.isDisable = !engine.playing
        }
    }

    private fun chooseAndOpen() {
        val chooser = chooser("Open a script")
        chooser.showOpenDialog(stage)?.let { open(it.toPath()) }
    }

    private fun open(path: Path) {
        try {
            show(ScriptFiles.read(path), path)
        } catch (e: IOException) {
            fail("Could not open $path", e)
        }
    }

    private fun show(text: String, path: Path?) {
        file = path
        savedText = text
        editor.text = text
        title()
    }

    private fun save(saveAs: Boolean) {
        val target = file.takeUnless { saveAs }
            ?: chooser("Save the script").apply { initialFileName = name() }.showSaveDialog(stage)?.toPath()
            ?: return
        try {
            val text = editor.text
            ScriptFiles.write(target, text)
            file = target
            savedText = text
            title()
            status.text = "Saved $target"
        } catch (e: IOException) {
            fail("Could not save $target", e)
        }
    }

    private fun chooser(title: String) = FileChooser().apply {
        this.title = title
        extensionFilters += FileChooser.ExtensionFilter("Live scripts", "*.live.kts", "*.kts")
        extensionFilters += FileChooser.ExtensionFilter("All files", "*.*")
        file?.parent?.toFile()?.let { initialDirectory = it }
    }

    private fun name() = file?.fileName?.toString() ?: ScriptFiles.SAMPLE_NAME

    private fun title() {
        val modified = editor.text != savedText
        stage.title = (if (modified) "• " else "") + name() + " — Groovebox Studio"
        fileLabel.text = (file?.toString() ?: "${ScriptFiles.SAMPLE_NAME} (not saved)") + if (modified) " · modified" else ""
    }

    private fun fail(what: String, e: Exception) {
        Alert(Alert.AlertType.ERROR, "$what: ${e.message}").apply { initOwner(stage) }.show()
    }

    private fun close() {
        timer.stop()
        engine.close()
        host.close()
    }

    /** The master filter of a studio that has none yet: always off, and a switch that does nothing. */
    private object NoMasterFilter : MasterFilter {
        override fun position() = 0.5
        override fun toggle() {}
    }

    internal companion object {
        /** The argument that runs the studio on the fake host and engine, silently. */
        const val FAKE = "--fake"

        /**
         * [evaluation] as it came out once its jam was given to [publish]: a script can compile and
         * run and still make a jam the engine cannot play, a synth it does not have or an effect
         * with nothing to play it, and that is an error in the script like any other.
         */
        fun published(evaluation: Evaluation, publish: (LiveJam) -> Unit): Evaluation {
            if (evaluation !is Evaluation.Success) return evaluation
            return try {
                publish(evaluation.jam)
                evaluation
            } catch (refused: IllegalArgumentException) {
                val error = Diagnostic(Diagnostic.Severity.ERROR, refused.message ?: "the engine cannot play this jam")
                Evaluation.Failure(evaluation.warnings + error, evaluation.timings)
            }
        }

        // the box's own size for its scope and engine page, which draw to fixed coordinates
        const val VIEW_WIDTH = 830.0
        const val VIEW_HEIGHT = 354.0
        val EVALUATE = KeyCodeCombination(KeyCode.ENTER, KeyCombination.SHORTCUT_DOWN)
        val TAKE_NOW = KeyCodeCombination(KeyCode.ENTER, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
        val OPEN = KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN)
        val SAVE = KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN)
        val SAVE_AS = KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
    }
}
