package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.MixLevels
import io.groovebox.controls.Glyph
import io.groovebox.controls.StudioIcon
import io.groovebox.live.LiveJam
import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.engine.GrooveboxLiveEngine
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.FakeScriptHost
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.host.ScriptHost
import io.groovebox.studio.completion.CompletionPopup
import io.groovebox.studio.completion.KnownNames
import io.groovebox.studio.completion.ParameterPopup
import io.groovebox.studio.editor.Score
import io.groovebox.studio.editor.ScriptEditor
import io.groovebox.studio.knobs.ScriptKnob
import io.groovebox.studio.mixer.EngineFilter
import io.groovebox.studio.mixer.TrackPads
import io.groovebox.studio.score.BarChords
import io.groovebox.studio.score.Glow
import io.groovebox.studio.score.Glows
import io.groovebox.studio.score.ScoreColours
import io.groovebox.studio.script.ScriptDocument
import io.groovebox.studio.script.ScriptFiles
import io.groovebox.studio.session.ScriptSession
import io.groovebox.studio.session.SessionView
import io.groovebox.ui.EngineView
import io.groovebox.ui.Look
import javafx.animation.AnimationTimer
import javafx.application.Application
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonBase
import javafx.scene.control.ButtonType
import javafx.scene.control.CheckMenuItem
import javafx.scene.control.Label
import javafx.scene.control.Menu
import javafx.scene.control.MenuBar
import javafx.scene.control.MenuItem
import javafx.scene.control.SeparatorMenuItem
import javafx.scene.control.ToggleButton
import javafx.scene.control.Tooltip
import javafx.scene.image.ImageView
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyCodeCombination
import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.shape.Rectangle
import javafx.stage.FileChooser
import javafx.stage.Stage
import java.io.IOException
import java.nio.file.Path
import java.util.prefs.Preferences

/**
 * The live-coding studio, laid out as the box is: the script on its screen, and at the bottom Play,
 * the clock and a pad for each track, with its level and its fader on it. The script is a score, with
 * the notes of each track over its code and knobs beside it; under it, one at a time and when asked
 * for, are the box's master scope, with the spectrum of each track behind it, and its engine page.
 * Ctrl+Enter evaluates the script and the engine plays the jam it makes from the next loop;
 * Ctrl+Shift+Enter plays it at once. Ctrl+. plays and stops, and so does Space, as on the box, when
 * it is not typed into the script.
 *
 * Scripts are compiled by the Kotlin compiler in this JVM and played by the groovebox's engine.
 * With `--fake` it runs on their fakes instead, as the pictures for the docs are taken: the host
 * reports an error wherever the word `error` is, and the engine plays nothing but keeps time.
 * With `--silent` the compiler is the real one and only the engine a fake: scripts run as they
 * do, and still nothing sounds.
 *
 * While a jam plays, the words of the script its notes are written at glow as they sound.
 *
 * The code is on a dark screen, as the box's screens are, or on light paper for a bright room;
 * the choice is kept for the next start, except on the fakes, where `--light` asks for paper.
 */
class Studio : Application() {
    private lateinit var engine: LiveEngine
    private lateinit var session: ScriptSession
    // only the fake engine needs the frames to keep its time; the real one keeps its own
    private var clock: FakeEngineClock? = null

    private val document = ScriptDocument()
    private val editor = ScriptEditor()
    private val score = Score(editor)
    private lateinit var scope: ScopePage
    private lateinit var engineView: EngineView
    private val pads = TrackPads(editor::reveal)
    private val play = Button()
    private val playGlyph = Glyph.play(GLYPH, Color.WHITE)
    private val stopGlyph = Glyph.stop(GLYPH, Color.WHITE)
    private val playFace = StackPane()
    // whether the key that plays and stops is down, as one held is sent again and again
    private var playKeyHeld = false
    private val bpm = Label()
    private val barAndBeat = Label()
    private val ofBars = Label()
    private val load = Label()
    private val status = Label("Ctrl+. plays and stops, Ctrl+Enter plays a change from the next loop, Ctrl+Shift+Enter at once")
    private val fileLabel = Label()
    private val light = CheckMenuItem("Light paper")
    private val rolls = CheckMenuItem("Piano rolls").apply { accelerator = ROLLS }
    private val chips = Page.entries.associateWith { ToggleButton(it.title) }
    private val pages = StackPane()
    private var page = Page.SCORE
    private lateinit var pageNodes: Map<Page, Node>
    private lateinit var root: BorderPane
    private lateinit var stage: Stage
    // where the theme is kept between starts; the fakes take pictures and leave it alone
    private var preferences: Preferences? = null
    private var observed: AudioEngine.LiveSession? = null
    private var loadShown = 0L
    // where a hand has put the filter since the last frame
    private var filterTurned: Double? = null

    override fun start(stage: Stage) {
        this.stage = stage
        val fake = FAKE in parameters.unnamed || SILENT in parameters.unnamed
        val host: ScriptHost
        if (fake) {
            val fakeEngine = FakeLiveEngine()
            engine = fakeEngine
            clock = FakeEngineClock(fakeEngine)
            host = if (FAKE in parameters.unnamed) FakeScriptHost() else KotlinScriptHost()
        } else {
            // the device opened while the window does, so Play is heard at once; Play says so if it cannot be
            engine = GrooveboxLiveEngine().also { runCatching { it.warm() } }
            // warms the compiler up at once, while the window opens, so the first Ctrl+Enter is quick
            host = KotlinScriptHost()
        }
        session = ScriptSession(engine, host, editor, Told(), Platform::runLater)
        val filter = EngineFilter(engine) {
            filterTurned = it
            releaseFilter()
        }
        pads.onFilter(filter::toggle, { filterTurned = it }, ::releaseFilter)
        engineView = EngineView(VIEW_WIDTH, VIEW_HEIGHT, engine.engineSource, filter, {}, { turnTo(Page.SCOPE) })
        scope = ScopePage(VIEW_WIDTH, VIEW_HEIGHT, engine.engineSource)
        root = BorderPane(screens(), header(), null, VBox(transportBar(), statusLine()), null)
        root.styleClass += "studio"
        root.style = palette()
        if (!fake) preferences = Preferences.userNodeForPackage(Studio::class.java)
        light.isSelected = preferences?.getBoolean(LIGHT_KEY, false) ?: (LIGHT in parameters.unnamed)
        theme()
        rolls.isSelected = preferences?.getBoolean(ROLLS_KEY, true) ?: true
        score.rolls.all(rolls.isSelected)
        val scene = Scene(root, 1220.0, 860.0)
        scene.stylesheets += Studio::class.java.getResource("studio.css")!!.toExternalForm()
        scene.addEventFilter(KeyEvent.KEY_PRESSED, ::shortcut)
        scene.addEventFilter(KeyEvent.KEY_RELEASED) { playKeyHeld = false }
        // a key let go of in another window is not heard of here
        stage.focusedProperty().addListener { _ -> playKeyHeld = false }
        stage.icons.setAll(StudioIcon.sizes())
        stage.scene = scene
        stage.minWidth = 960.0
        stage.minHeight = 600.0

        val path = parameters.unnamed.firstOrNull { it !in setOf(FAKE, SILENT, LIGHT) }?.let { Path.of(it) }
        if (path != null) open(path) else show(document.example(ScriptFiles.START_NAME))
        editor.area.textProperty().addListener { _, _, _ -> title() }
        editor.completion.suggest = host::complete
        editor.parameters.ways = host::ways
        editor.completion.names = KnownNames()::of
        editor.knobs.onRelease = session::release
        pads.onRelease = ::releaseFader
        stage.setOnCloseRequest { if (mayDiscard("Close the studio without them?")) close() else it.consume() }
        stage.show()
        editor.area.requestFocus()
        // evaluate once at the start, so the engine page shows the script's tracks before Play
        session.evaluate(takeNow = false)
        timer.start()
    }

    // the box's colours as looked-up colours, so studio.css paints with Look rather than copies of it
    private fun palette() = listOf(
        "body" to Look.BODY, "body-edge" to Look.BODY_EDGE, "room" to Look.ROOM, "ink" to Look.INK,
        "quiet-ink" to Look.QUIET_INK, "screen" to Look.SCREEN, "screen-row" to Look.SCREEN_ROW,
        "screen-text" to Look.SCREEN_TEXT, "screen-dim" to Look.SCREEN_DIM, "cell-on" to Look.CELL_ON,
        "playhead" to Look.PLAYHEAD, "pad-empty" to Color.web(Look.PAD_EMPTY), "pad-text" to Color.web(Look.PAD_TEXT),
    ).joinToString(" ") { (name, colour) -> "-look-$name: ${Look.web(colour)};" } +
        " -look-play: ${Look.PLAY}; -look-pad-hit: ${Look.PAD_HIT}; -look-pad-strong: ${Look.PAD_STRONG};" +
        " -look-chip-on: ${Look.CHIP_ON}; -look-chip-on-text: ${Look.CHIP_ON_TEXT};" +
        " -look-chip-off: ${Look.CHIP_OFF}; -look-chip-off-text: ${Look.CHIP_OFF_TEXT};"

    // the code takes what height the page under it leaves
    private fun screens(): Node {
        // a node of its own size, so the page and not the code gives way in a low window
        val code = StackPane(score.node).apply {
            styleClass += "code"
            minHeight = 160.0
            prefHeight = 160.0
        }
        VBox.setVgrow(code, Priority.ALWAYS)
        pageNodes = mapOf(
            Page.SCOPE to scope.node,
            Page.ENGINE to ScaledPage(engineView.node(), VIEW_WIDTH, VIEW_HEIGHT),
        )
        turnTo(Page.SCORE)
        return VBox(GAP, rounded(code), pages).apply { padding = Insets(0.0, MARGIN, 0.0, MARGIN) }
    }

    // the screens of the box have round corners, which what is drawn on them is cut to
    private fun rounded(screen: Region) = screen.apply {
        clip = Rectangle().also {
            it.widthProperty().bind(widthProperty())
            it.heightProperty().bind(heightProperty())
            it.arcWidth = 20.0
            it.arcHeight = 20.0
        }
    }

    /** Shows [next] under the code. Only the page shown listens to the engine: one tap is all it has. */
    private fun turnTo(next: Page) {
        observe(null)
        page = next
        pages.children.setAll(listOfNotNull(pageNodes[next]))
        // the score is the script itself, and has the whole height
        pages.isManaged = next != Page.SCORE
        chips.forEach { (page, chip) -> chip.isSelected = page == next }
        observe(observed)
    }

    private fun observe(live: AudioEngine.LiveSession?) {
        when (page) {
            Page.SCORE -> {}
            Page.SCOPE -> scope.observe(live)
            Page.ENGINE -> engineView.observe(live)
        }
    }

    private fun header(): Node {
        // the box's own knob, as on the window's icon, from a picture large enough for a dense screen
        val logo = ImageView(StudioIcon.sizes().first { it.width >= 2 * LOGO }).apply {
            id = "studio-logo"
            fitWidth = LOGO
            fitHeight = LOGO
            isSmooth = true
        }
        val name = Label("groovebox live", logo).apply {
            styleClass += "wordmark"
            graphicTextGap = 9.0
        }
        fun item(title: String, keys: KeyCombination?, action: () -> Unit) = MenuItem(title).apply {
            accelerator = keys
            setOnAction { action() }
        }
        light.setOnAction {
            theme()
            preferences?.putBoolean(LIGHT_KEY, light.isSelected)
        }
        rolls.setOnAction {
            score.rolls.all(rolls.isSelected)
            score.layRolls()
            preferences?.putBoolean(ROLLS_KEY, rolls.isSelected)
        }
        val menus = MenuBar(
            Menu("File", null, item("Open…", OPEN, ::chooseAndOpen), item("Save", SAVE) { save(saveAs = false) },
                item("Save as…", SAVE_AS) { save(saveAs = true) }),
            Menu("Edit", null, item("Undo", UNDO) { editor.area.undo() }, item("Redo", REDO) { editor.area.redo() },
                SeparatorMenuItem(), item("Comment lines", COMMENT) { editor.toggleComments() },
                item("Complete", CompletionPopup.OPEN) { editor.completion.open() },
                item("Parameters of a call", ParameterPopup.OPEN) { editor.parameters.open() }),
            Menu("Playback", null, item("Play or stop", PLAY, session::playOrStop), SeparatorMenuItem(),
                item("Evaluate", EVALUATE) { session.evaluate(takeNow = false) }, item("Take now", TAKE_NOW) { session.evaluate(takeNow = true) }),
            Menu("Examples", null, *ScriptFiles.EXAMPLES.map { (name, title) ->
                item(title, null) { openExample(name) }
            }.toTypedArray()),
            Menu("View", null, item("Fold all tracks", FOLD) { editor.foldAll(true) },
                item("Unfold all tracks", UNFOLD) { editor.foldAll(false) }, SeparatorMenuItem(), rolls, light),
        )
        menus.minWidth = Region.USE_PREF_SIZE
        fileLabel.styleClass += "file"
        fileLabel.minWidth = 0.0
        fileLabel.maxWidth = Double.MAX_VALUE
        HBox.setHgrow(fileLabel, Priority.ALWAYS)
        chips.forEach { (page, chip) ->
            chip.styleClass += "page-chip"
            chip.tooltip = Tooltip(page.tells)
            chip.minWidth = Region.USE_PREF_SIZE
            chip.setOnAction { turnTo(page) }
        }
        name.minWidth = Region.USE_PREF_SIZE
        return HBox(6.0, name, menus, fileLabel, *chips.values.toTypedArray()).apply {
            alignment = Pos.CENTER_LEFT
            padding = Insets(10.0, MARGIN, 10.0, MARGIN)
        }
    }

    private fun transportBar(): Node {
        play.id = "studio-play"
        play.setPrefSize(72.0, 58.0)
        play.minWidth = 60.0
        play.maxHeight = Double.MAX_VALUE
        play.setOnAction { session.playOrStop() }
        play.graphic = VBox(5.0, playFace, Label("Ctrl+.").apply { styleClass += "command-keys" }).apply { alignment = Pos.CENTER }
        showPlaying(false)
        bpm.styleClass += "tempo"
        barAndBeat.styleClass += "digits"
        // as wide as the longest it says, so the units after it stand still
        bpm.minWidth = Region.USE_PREF_SIZE
        barAndBeat.minWidth = 44.0
        // one over the other, as the width is the pads'
        fun line(vararg parts: Node) = HBox(8.0, *parts).apply { alignment = Pos.BASELINE_LEFT }
        val clock = VBox(line(barAndBeat, ofBars), line(bpm, Label("bpm"))).apply {
            styleClass += "clock"
            alignment = Pos.CENTER_LEFT
            minWidth = Region.USE_PREF_SIZE
        }
        pads.show(engine.engineSource)
        HBox.setHgrow(pads.node, Priority.ALWAYS)
        val evaluate = command("Evaluate", "Ctrl+Enter", "Play the script from the next loop") { session.evaluate(takeNow = false) }
        evaluate.styleClass += "evaluate"
        val takeNow = command("Take now", "Ctrl+Shift+Enter", "Play the script at once") { session.evaluate(takeNow = true) }
        return HBox(GAP, play, clock, pads.node, evaluate, takeNow).apply {
            styleClass += "transport"
            padding = Insets(GAP, MARGIN, 0.0, MARGIN)
            minHeight = Region.USE_PREF_SIZE
        }
    }

    // a button with the keys that do the same under its name
    private fun command(name: String, keys: String, tells: String, action: () -> Unit) = Button().apply {
        styleClass += "command"
        graphic = VBox(Label(name).apply { styleClass += "command-name" }, Label(keys).apply { styleClass += "command-keys" })
            .apply { alignment = Pos.CENTER }
        accessibleText = name
        tooltip = Tooltip(tells)
        minWidth = Region.USE_PREF_SIZE
        maxHeight = Double.MAX_VALUE
        setOnAction { action() }
    }

    private fun showPlaying(playing: Boolean) {
        val glyph = if (playing) stopGlyph else playGlyph
        if (playFace.children.firstOrNull() === glyph) return
        playFace.children.setAll(glyph)
        play.accessibleText = if (playing) "Stop" else "Play"
        play.tooltip = Tooltip(if (playing) "Stop; the jam stays, to play again" else "Play the jam from its first beat")
    }

    private fun say(what: String, failed: Boolean) {
        status.text = what
        status.styleClass -= "failed"
        if (failed) status.styleClass += "failed"
    }

    private fun theme() {
        editor.colours = if (light.isSelected) ScoreColours.PAPER else ScoreColours.SCREEN
        if (light.isSelected) {
            if ("light" !in root.styleClass) root.styleClass += "light"
        } else {
            root.styleClass -= "light"
        }
    }

    private fun statusLine(): Node {
        status.styleClass += "status"
        status.id = "studio-status"
        status.maxWidth = Double.MAX_VALUE
        HBox.setHgrow(status, Priority.ALWAYS)
        load.styleClass += "status"
        load.minWidth = Region.USE_PREF_SIZE
        val line = HBox(12.0, status, load)
        line.alignment = Pos.CENTER_LEFT
        line.padding = Insets(8.0, MARGIN, 10.0, MARGIN)
        return line
    }

    private fun shortcut(event: KeyEvent) {
        val focused = root.scene.focusOwner
        val action: (() -> Unit)? = when {
            playsOrStops(event, inCode = focused === editor.area) -> {
                {
                    if (!playKeyHeld) session.playOrStop()
                    playKeyHeld = true
                }
            }
            // as Space is taken, a button gone to by Tab is pressed with Enter
            ENTER.match(event) && focused is ButtonBase -> focused::fire
            TAKE_NOW.match(event) -> { { session.evaluate(takeNow = true) } }
            EVALUATE.match(event) -> { { session.evaluate(takeNow = false) } }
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

    // what the session has to say, in the status line, under the code and in the score
    private inner class Told : SessionView {
        override fun evaluating() {
            editor.completion.close()
            editor.parameters.close()
            status.text = "Evaluating…"
        }

        override fun evaluated(result: Evaluation, takenNow: Boolean) {
            when (result) {
                is Evaluation.Success -> {
                    score.show(result.jam)
                    pads.show(engine.engineSource)
                    editor.showDiagnostics(result.warnings)
                }
                is Evaluation.Failure -> editor.showDiagnostics(result.diagnostics)
                Evaluation.Superseded -> {}
            }
            say(Readouts.status(result, takenNow), failed = result is Evaluation.Failure)
        }

        override fun settled(knob: ScriptKnob) =
            say("${knob.range.label} of ${knob.track} is ${knob.range.read(knob.value.toDouble())}", failed = false)

        override fun redrawn(jam: LiveJam) = score.show(jam)

        override fun failed(what: String) = say(what, failed = true)
    }

    // the knobs, the faders and the filter moved since the last frame, each once however far the hand went
    private fun turnKnob() {
        editor.knobs.take()?.let { (knob, written) -> session.turn(knob, written) }
    }

    private fun turnFader() {
        pads.take()?.let { (track, written) -> session.turnGain(track, written) }
    }

    private fun turnFilter() {
        val position = filterTurned ?: return
        filterTurned = null
        session.turnFilter(position)
    }

    // a key or a click lets go before the frame that would take what it did
    private fun releaseFader(track: String) {
        turnFader()
        session.release(editor.gain(track))
    }

    private fun releaseFilter() {
        turnFilter()
        session.release(editor.filter() ?: return)
    }

    private val timer = object : AnimationTimer() {
        override fun handle(now: Long) {
            clock?.tick(now)
            turnKnob()
            turnFader()
            turnFilter()
            session.tick(now)
            val live = engine.live()
            if (live !== observed) {
                observed = live
                observe(live)
            }
            val position = engine.position()
            val beat = position?.beat() ?: -1.0
            val readings = live?.diagnostics()
            when (page) {
                Page.SCORE -> {}
                Page.SCOPE -> scope.refresh(now, beat)
                Page.ENGINE -> engineView.refresh(now, beat, readings)
            }
            score.refresh(beat, engine.engineSource, editor.colours)
            glow(beat, now)
            val jam = engine.heard() ?: session.newest
            bpm.text = Readouts.bpm(position?.bpm() ?: jam.bpm)
            barAndBeat.text = Readouts.barAndBeat(jam, beat)
            ofBars.text = "of ${BarChords.bars(jam)}"
            // twice a second, as fast as numbers can be read
            if (now - loadShown > LOAD_NANOS) {
                loadShown = now
                load.text = Readouts.load(readings)
            }
            showPlaying(engine.playing)
        }
    }

    // the words of the script that sound, and the pads of their tracks
    private fun glow(beat: Double, now: Long) {
        val sounding = session.sounding
        if (sounding == null) {
            editor.glow(emptyMap(), null, inHand())
            mix(emptyMap(), now)
            return
        }
        val new = session.arrived(sounding)
        if (new.isNotEmpty()) editor.flash(new, sounding.trail)
        val jam = sounding.jam
        val lanes = engine.engineSource
        val silent = (0 until lanes.lanes()).filterNot(lanes::heard).map(lanes::laneName).toSet()
        editor.glow(Glows.at(jam, beat, silent), sounding.trail, inHand())
        mix(Glows.tracks(jam, beat, silent), now)
    }

    private fun inHand(): ScriptKnob? = pads.pointedAt?.let(editor::gain) ?: if (pads.filterPointedAt) editor.filter() else null

    // the pads as a mixer: the levels the engine makes, and the gains of the newest jam
    private fun mix(glows: Map<String, Glow>, now: Long) {
        val gains = session.newest.tracks.associate { it.name to it.gain.toDouble() }
        pads.refresh(glows, observed?.levels() ?: MixLevels.SILENT, now, { gains[it] ?: 1.0 }, editor::hasGain)
        pads.showFilter(engine.filter, editor.hasFilter)
    }

    private fun chooseAndOpen() {
        if (!mayDiscard("Open another in its place?")) return
        val chooser = chooser("Open a script")
        chooser.showOpenDialog(stage)?.let { open(it.toPath()) }
    }

    private fun open(path: Path) {
        try {
            show(document.open(path))
        } catch (e: IOException) {
            fail("Could not open $path", e)
        }
    }

    // whether the script may go: it is all saved, or the person says yes to [question]
    private fun mayDiscard(question: String): Boolean {
        if (!document.modified(editor.text)) return true
        val answer = Alert(Alert.AlertType.CONFIRMATION, "The script has changes that are not saved. $question").apply {
            initOwner(stage)
            headerText = null
        }.showAndWait()
        return answer.orElse(null) == ButtonType.OK
    }

    private fun openExample(name: String) {
        if (!mayDiscard("Open the example in its place?")) return
        show(document.example(name))
        status.text = "Opened the example $name: Ctrl+Enter plays it from the next loop"
    }

    // the script just opened in the document
    private fun show(text: String) {
        score.rolls.forget()
        editor.text = text
        title()
    }

    private fun save(saveAs: Boolean) {
        val target = document.file.takeUnless { saveAs }
            ?: chooser("Save the script").apply { initialFileName = document.name }.showSaveDialog(stage)?.toPath()
            ?: return
        try {
            document.save(editor.text, target)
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
        document.folder?.let { initialDirectory = it.toFile() }
    }

    private fun title() {
        stage.title = document.title(editor.text)
        fileLabel.text = document.label(editor.text)
        fileLabel.tooltip = document.file?.let { Tooltip(it.toString()) }
    }

    private fun fail(what: String, e: Exception) {
        Alert(Alert.AlertType.ERROR, "$what: ${e.message}").apply { initOwner(stage) }.show()
    }

    private fun close() {
        timer.stop()
        session.close()
    }

    /** The pages under the code, by the name on the chip, and what the chip [tells] of them. */
    private enum class Page(val title: String, val tells: String) {
        SCORE("Score", "The script alone, with the notes of each track over its code"),
        SCOPE("Scope", "The master as waves, or each track by pitch"),
        ENGINE("Engine", "The signal from the tracks to the sound card"),
    }

    internal companion object {
        /** The argument that runs the studio on the fake host and engine, silently. */
        const val FAKE = "--fake"

        /** The argument that runs scripts through the real compiler on the fake engine, silently. */
        const val SILENT = "--silent"

        /** The argument that shows the code on light paper, for a picture on the fakes. */
        const val LIGHT = "--light"

        // the key the theme is kept under between starts
        private const val LIGHT_KEY = "light"
        private const val ROLLS_KEY = "rolls"

        // the box's own size for its scope and engine page, which draw to fixed coordinates
        const val VIEW_WIDTH = 830.0
        const val VIEW_HEIGHT = 354.0

        // the space around the box's parts, and between them
        private const val MARGIN = 16.0
        private const val GAP = 10.0
        private const val GLYPH = 20.0
        private const val LOGO = 28.0
        private const val LOAD_NANOS = 500_000_000L
        // as the live coders' own tools stop; Ctrl+Space is left to completing code
        val PLAY = KeyCodeCombination(KeyCode.PERIOD, KeyCombination.SHORTCUT_DOWN)
        private val SPACE = KeyCodeCombination(KeyCode.SPACE)
        private val ENTER = KeyCodeCombination(KeyCode.ENTER)

        /** Whether [event] is a key that plays and stops: Ctrl+. anywhere, and Space but [inCode], where it is typed. */
        fun playsOrStops(event: KeyEvent, inCode: Boolean): Boolean = PLAY.match(event) || !inCode && SPACE.match(event)

        val EVALUATE = KeyCodeCombination(KeyCode.ENTER, KeyCombination.SHORTCUT_DOWN)
        val TAKE_NOW = KeyCodeCombination(KeyCode.ENTER, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
        val OPEN = KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN)
        val SAVE = KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN)
        val SAVE_AS = KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)

        // the editor answers to these itself; the menu only tells them
        val UNDO = KeyCodeCombination(KeyCode.Z, KeyCombination.SHORTCUT_DOWN)
        val REDO = KeyCodeCombination(KeyCode.Z, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
        // as in IntelliJ
        val FOLD = KeyCodeCombination(KeyCode.MINUS, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
        val ROLLS = KeyCodeCombination(KeyCode.P, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
        val UNFOLD = KeyCodeCombination(KeyCode.EQUALS, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN)
        val COMMENT = KeyCodeCombination(KeyCode.SLASH, KeyCombination.SHORTCUT_DOWN)
    }
}
