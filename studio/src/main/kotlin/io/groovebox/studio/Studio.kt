package io.groovebox.studio

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.MixLevels
import io.groovebox.controls.Glyph
import io.groovebox.controls.StudioIcon
import io.groovebox.live.LiveJam
import io.groovebox.live.engine.FakeLiveEngine
import io.groovebox.live.engine.GrooveboxLiveEngine
import io.groovebox.live.engine.Knob
import io.groovebox.live.engine.KnobTurn
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.FakeScriptHost
import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.host.ScriptHost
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
import javax.sound.sampled.LineUnavailableException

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
    private lateinit var host: ScriptHost
    // only the fake engine needs the frames to keep its time; the real one keeps its own
    private var clock: FakeEngineClock? = null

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
    private var file: Path? = null
    // what an unsaved script is called and saved as by default: the example it came from
    private var untitled = ScriptFiles.START_NAME
    // where the theme is kept between starts; the fakes take pictures and leave it alone
    private var preferences: Preferences? = null
    private var savedText = ""
    // the newest jam, shown while nothing plays
    private var newest = LiveJam.silent()
    private var observed: AudioEngine.LiveSession? = null
    private var evaluations = 0
    private var loadShown = 0L
    // the script as it was last evaluated, but for the numbers knobs have changed since, and those turns
    private var sent = ""
    private val turnsSince = mutableListOf<KnobTurn>()
    private val settling = Settling()
    // what the status line last said went wrong as the jam played, so it is said once
    private var toldFailure: String? = null
    // where a hand has put the filter since the last frame
    private var filterTurned: Double? = null
    private val scripts = SentScripts()

    override fun start(stage: Stage) {
        this.stage = stage
        val fake = FAKE in parameters.unnamed || SILENT in parameters.unnamed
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
        if (path != null) open(path) else show(ScriptFiles.start(), null)
        editor.area.textProperty().addListener { _, _, _ -> title() }
        editor.completion.suggest = host::complete
        editor.parameters.ways = host::ways
        editor.completion.names = KnownNames()::of
        editor.knobs.onRelease = settling::release
        pads.onRelease = { track ->
            // a key moves the fader and lets go of it at once, before the frame that would take it
            turnFader()
            settling.release(editor.gain(track))
        }
        stage.setOnCloseRequest { if (mayDiscard("Close the studio without them?")) close() else it.consume() }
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
            Menu("Playback", null, item("Play or stop", PLAY, ::playOrStop), SeparatorMenuItem(),
                item("Evaluate", EVALUATE) { evaluate(takeNow = false) }, item("Take now", TAKE_NOW) { evaluate(takeNow = true) }),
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
        play.setOnAction { playOrStop() }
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
        val evaluate = command("Evaluate", "Ctrl+Enter", "Play the script from the next loop") { evaluate(takeNow = false) }
        evaluate.styleClass += "evaluate"
        val takeNow = command("Take now", "Ctrl+Shift+Enter", "Play the script at once") { evaluate(takeNow = true) }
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

    private fun playOrStop() {
        if (engine.playing) return engine.stop()
        toldFailure = null
        // the device may be another program's, or gone
        failureOf(engine::play)?.let { say("Cannot play: $it", failed = true) }
    }

    private fun say(what: String, failed: Boolean) {
        status.text = what
        status.styleClass -= "failed"
        if (failed) status.styleClass += "failed"
    }

    // what goes wrong as the jam plays is said once: a param that fails on every beat fails alike
    private fun tellFailure(live: AudioEngine.LiveSession?) {
        val failure = engine.failure ?: return
        val dead = live?.failure()?.isPresent == true
        if (dead) engine.stop()
        val what = if (dead) "The engine failed and has stopped" else "A param failed as the jam played, and its knob stays where it was"
        val told = "$what: ${describe(failure)}"
        if (told == toldFailure) return
        toldFailure = told
        say(told, failed = true)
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
                    if (!playKeyHeld) playOrStop()
                    playKeyHeld = true
                }
            }
            // as Space is taken, a button gone to by Tab is pressed with Enter
            ENTER.match(event) && focused is ButtonBase -> focused::fire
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

    /**
     * Evaluates the script. After a knob was [turned] it is only to settle that the script makes what
     * is playing already, and nothing is said of it unless it does not.
     */
    private fun evaluate(takeNow: Boolean, turned: ScriptKnob? = null) {
        if (turned == null) {
            editor.completion.close()
            editor.parameters.close()
            // or the knob would send the same script again, and take the place of this one
            settling.forget()
        }
        toldFailure = null
        val evaluation = ++evaluations
        if (turned == null) status.text = "Evaluating…"
        sent = editor.text
        turnsSince.clear()
        // from the text the compiler is given: it may be edited before the answer comes
        val trail = editor.trail()
        val written = editor.text
        host.evaluate(written).thenAccept { result ->
            Platform.runLater { evaluated(result, takeNow, evaluation, written, trail, turned) }
        }
    }

    private fun evaluated(answer: Evaluation, takeNow: Boolean, evaluation: Int, written: String, trail: TextTrail, turned: ScriptKnob?) {
        // the host supersedes old requests itself; this only keeps a late answer off the screen
        if (evaluation != evaluations || answer is Evaluation.Superseded) return
        // knobs turned while the compiler worked are in the script now, though not in the one it was given
        val evaluated = if (answer !is Evaluation.Success) answer else
            answer.copy(jam = turnsSince.fold(answer.jam) { jam, turn -> turn.on(jam) })
        if (turned != null && evaluated is Evaluation.Success && evaluated.jam == newest) {
            // the knobs shown do not know the gain of a track that is folded away
            val knob = when (turned.knob) {
                Knob.Gain -> editor.gain(turned.track)
                KnobTurn.FILTER -> editor.filter()
                else -> null
            } ?: editor.knobs.now(turned)
            say("${knob.range.label} of ${knob.track} is ${knob.range.read(knob.value.toDouble())}", failed = false)
            return
        }
        val result = published(evaluated, engine::publish)
        when (result) {
            is Evaluation.Success -> {
                if (takeNow) engine.takeNow()
                newest = result.jam
                score.show(result.jam)
                pads.show(engine.engineSource)
                // the jam before it sounds until its loop is over, so both are kept
                scripts.add(SentScripts.Sent(result.jam, trail, written, sent, asked = turned == null), engine.heard())
                editor.showDiagnostics(result.warnings)
            }
            is Evaluation.Failure -> editor.showDiagnostics(result.diagnostics)
            Evaluation.Superseded -> {}
        }
        say(Readouts.status(result, takeNow), failed = result is Evaluation.Failure)
    }

    // a knob turned since the last frame: its number goes into the script and its value to the engine,
    // which plays it at once, where a script compiled again would be heard a loop later
    private fun turnKnob() {
        val (knob, written) = editor.knobs.take() ?: return
        val value = ScriptKnobs.number(written) ?: return
        if (value.toDouble() == knob.value.toDouble()) return
        val settled = editor.text == sent
        editor.write(knob, written)
        if (settled) resent()
        turned(KnobTurn(knob.track, knob.knob, knob.value, value))
    }

    // a number a hand has written is in what was sent as well, as the engine has it already
    private fun resent() {
        scripts.rewritten(sent, editor.text)
        sent = editor.text
    }

    private fun releaseFilter() {
        // a key or a click lets go before the frame that would take it
        turnFilter()
        settling.release(editor.filter() ?: return)
    }

    // the filter moved since the last frame, which a script with none over its mix is given first
    private fun turnFilter() {
        val position = filterTurned ?: return
        filterTurned = null
        val settled = editor.text == sent
        val knob = editor.filter(add = position != FilterScale.OFF) ?: return
        val written = knob.range.written(position)
        val value = ScriptKnobs.number(written) ?: return
        if (value.toDouble() != knob.value.toDouble()) editor.write(knob, written)
        if (settled) resent()
        if (value.toDouble() != knob.value.toDouble()) turned(KnobTurn(knob.track, knob.knob, knob.value, value))
    }

    // a fader moved since the last frame, which is the track's gain turned: a track the script gives
    // none, and so plays at 1, is given one first
    private fun turnFader() {
        val (track, written) = pads.take() ?: return
        val value = ScriptKnobs.number(written) ?: return
        val settled = editor.text == sent
        val knob = editor.gain(track, add = true) ?: return
        if (value.toDouble() != knob.value.toDouble()) editor.write(knob, written)
        if (settled) resent()
        if (value.toDouble() != knob.value.toDouble()) turned(KnobTurn(track, Knob.Gain, knob.value, value))
    }

    // [turn] was made in the script, and is now in the jams made of it
    private fun turned(turn: KnobTurn) {
        turnsSince += turn
        // the jams the engine has are known by identity, so each is turned once and given back as it is
        val turned = mutableListOf<Pair<LiveJam, LiveJam>>()
        fun of(jam: LiveJam) = turned.firstOrNull { it.first === jam }?.second ?: turn.on(jam).also { turned += jam to it }
        scripts.turn(::of)
        val before = TrackNotes.master(newest)
        newest = of(newest)
        // an effect turned on or off, or a repeat moved, looks otherwise in the score
        if (turn.knob is Knob.Master && TrackNotes.master(newest) != before) score.show(newest)
        engine.turn(::of)
    }

    // the hand has let go of a knob: the script is compiled when it has rested a while, but not
    // with other changes in it, which wait for Ctrl+Enter
    private fun settle(now: Long) {
        val knob = settling.rested(now) ?: return
        // the turns of one go are undone in one go, and the next ones apart from them
        editor.area.undoManager.preventMerge()
        if (editor.text == sent) evaluate(takeNow = false, turned = knob)
    }

    private val timer = object : AnimationTimer() {
        override fun handle(now: Long) {
            clock?.tick(now)
            turnKnob()
            turnFader()
            turnFilter()
            settle(now)
            val live = engine.live()
            if (live !== observed) {
                observed = live
                observe(live)
            }
            tellFailure(live)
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
            val jam = engine.heard() ?: newest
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
        val sounding = scripts.of(engine.heard())
        if (sounding == null) {
            editor.glow(emptyMap(), null, inHand())
            mix(emptyMap(), now)
            return
        }
        val new = scripts.arrived(sounding)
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
        val gains = newest.tracks.associate { it.name to it.gain.toDouble() }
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
            show(ScriptFiles.read(path), path)
        } catch (e: IOException) {
            fail("Could not open $path", e)
        }
    }

    // whether the script may go: it is all saved, or the person says yes to [question]
    private fun mayDiscard(question: String): Boolean {
        if (editor.text == savedText) return true
        val answer = Alert(Alert.AlertType.CONFIRMATION, "The script has changes that are not saved. $question").apply {
            initOwner(stage)
            headerText = null
        }.showAndWait()
        return answer.orElse(null) == ButtonType.OK
    }

    // an example opens as a new script, under its own name, so Save asks where to put it
    private fun openExample(name: String) {
        if (!mayDiscard("Open the example in its place?")) return
        untitled = name
        show(ScriptFiles.example(name), null)
        status.text = "Opened the example $name: Ctrl+Enter plays it from the next loop"
    }

    private fun show(text: String, path: Path?) {
        file = path
        savedText = text
        score.rolls.forget()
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
        ScriptFiles.folder(file)?.let { initialDirectory = it.toFile() }
    }

    private fun name() = file?.fileName?.toString() ?: untitled

    private fun title() {
        val modified = editor.text != savedText
        stage.title = (if (modified) "• " else "") + name() + " — Groovebox Studio"
        fileLabel.text = name() + if (file == null) " (not saved)" else if (modified) " (modified)" else ""
        fileLabel.tooltip = file?.let { Tooltip(it.toString()) }
    }

    private fun fail(what: String, e: Exception) {
        Alert(Alert.AlertType.ERROR, "$what: ${e.message}").apply { initOwner(stage) }.show()
    }

    private fun close() {
        timer.stop()
        engine.close()
        host.close()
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
            } catch (refused: Exception) {
                // the engine's own refusal, or whatever a computed param of the script threw
                Evaluation.Failure(evaluation.warnings + Diagnostic(Diagnostic.Severity.ERROR, describe(refused)), evaluation.timings)
            }
        }

        /** Why [action] could not be done, or null if it was. */
        fun failureOf(action: () -> Unit): String? = try {
            action()
            null
        } catch (failed: Exception) {
            describe(failed)
        }

        // a refusal is written to be read; any other is as good as its kind
        private fun describe(failed: Throwable) = failed.message
            .takeIf { failed is IllegalArgumentException || failed is IllegalStateException || failed is LineUnavailableException }
            ?: "${failed::class.simpleName}: ${failed.message ?: "no message"}"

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
