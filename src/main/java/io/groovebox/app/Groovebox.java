package io.groovebox.app;

import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.DirectoryChooser;
import io.groovebox.model.Drum;
import javafx.stage.Stage;
import io.groovebox.session.Sounds;
import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.MixLevels;
import io.groovebox.audio.Sample;
import io.groovebox.audio.SampleBank;
import io.groovebox.audio.ScatterTiming;
import io.groovebox.audio.WavTape;
import io.groovebox.model.Note;
import io.groovebox.session.GridRow;
import io.groovebox.session.Instrument;
import io.groovebox.session.DancehallJam;
import io.groovebox.session.DaFunkJam;
import io.groovebox.session.DemoJam;
import io.groovebox.session.HipHopJam;
import io.groovebox.session.Playback;
import io.groovebox.session.Session;
import io.groovebox.session.MidiWindow;
import io.groovebox.session.MidiPart;
import io.groovebox.session.StudioTrack;
import io.groovebox.controls.Glyph;
import io.groovebox.controls.PanelKnob;
import io.groovebox.controls.StudioIcon;
import io.groovebox.controls.StudioPanels;
import io.groovebox.synth.ChannelFilter;
import io.groovebox.synth.EffectParams;
import io.groovebox.synth.LiveEffects;
import io.groovebox.synth.SynthRouting;
import io.groovebox.synth.SynthParams;
import io.groovebox.synth.SynthSetting;
import io.groovebox.synth.Waveform;

import javax.sound.sampled.LineUnavailableException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The jam as a box to play rather than a desk to write at: a screen, eight knobs, sixteen pads
 * and a chip per track. The same {@link Session} and {@link Playback} as the studio's, so what is
 * heard here is what the studio would play.
 *
 * <p>A chip per track, as the studio has them, picks what the rest is about: the drums, whose
 * selected row's steps the pads are and a press on one cycles, or a melody, whose bar the pads
 * show note by note and a press on one sounds. Which drum row is a matter for the screen, where
 * the whole kit is: a click on a row picks it, and so do the up and down arrows. The knobs
 * are the chip's: a drum row's level, a melody's synth. The mixer shares the same space and
 * holds the channel faders. The Effects view has its own space for master effects. Play and
 * tempo stay in reach in every view.
 * Space plays and stops.
 *
 * <p>Starts from {@code --config <file>} when given one - its melody, its tempo and its drums -
 * and otherwise with an empty workspace. With {@code --record <file.wav>} everything it plays is
 * also kept on a {@link WavTape}. {@link DemoJam}, {@link HipHopJam} and
 * {@link DancehallJam} can be loaded from the title bar.
 */
public final class Groovebox extends Application {
    private Stage stage;
    private SampleBank kit;
    private WavTape tape;
    private Box workspace;
    private Box demo;

    @Override
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        kit = SampleBank.load(Path.of("samples"), AudioEngine.DEFAULT_SAMPLE_RATE);
        Path recording = argument("--record");
        if (recording != null) tape = WavTape.open(recording, AudioEngine.DEFAULT_SAMPLE_RATE, 2);
        workspace = new Box(kit, tape, argument("--loops"), this::startShowcase);
        workspace.open(argument("--config"));
        stage.getIcons().setAll(StudioIcon.sizes());
        stage.setResizable(false);
        workspace.show(stage);
        stage.show();
    }

    // Keep the entire workspace, including edits, undo history, loaded samples and the selected bar.
    // Only one box at a time gets the output line and the JavaFX pulse.
    private void startShowcase() {
        workspace.suspend();
        try {
            demo = new Box(kit, tape, argument("--loops"), this::returnToWorkspace);
            demo.showcase(stage, workspace.buffer());
        } catch (Exception failure) {
            returnToWorkspace();
            Box.showError(failure);
        }
    }

    private void returnToWorkspace() {
        if (demo != null) demo.close();
        demo = null;
        workspace.show(stage);
    }

    @Override
    public void stop() throws IOException {
        if (demo != null) demo.close();
        if (workspace != null) workspace.close();
        if (tape != null) tape.close();
    }

    private Path argument(String option) {
        List<String> args = getParameters().getRaw();
        int index = args.indexOf(option);
        return index >= 0 && index + 1 < args.size() ? Path.of(args.get(index + 1)) : null;
    }
}

/** One session and its controls. A showcase has its own box for as long as it is on screen. */
final class Box {
    private enum View { INSTRUMENT, MIXER, EFFECTS, SCOPE, ENGINE }

    // how long a melody pad sounds its note: a voice is made with its length, not let go of
    private static final double AUDITION_SECONDS = 0.4;
    // wide enough that a knob's reading, such as 14.5 ct or 5.05 kHz, never meets its neighbour's
    private static final double KNOBS_WIDTH = 370;
    private static final double GAP = 20;
    // as tall as the knobs stand at their tallest, a melody's tabs over its two rows, so that the
    // pads below stay put whichever part is chosen
    private static final double KNOBS_HEIGHT = 222;
    /** How wide the box is inside its edge: the screen and the knobs beside it. */
    private static final double INSIDE = Screen.WIDTH + GAP + KNOBS_WIDTH;
    private static final double PLAY_WIDTH = 64;
    private static final double VIEW_HEIGHT = 354;
    private static final double LONGEST_DECAY_MILLIS = 2000;
    // a loop's filter all the way open is no filter at all, which is where a loop starts
    private static final double OPEN_CUTOFF = 18000;
    /** How a loop can be cut, each a length of slice in beats: the eighth is where one starts. */
    private static final Map<String, Double> CUTS = new LinkedHashMap<>();
    private static final double FIRST_CUT = 0.5;
    private static final int PEAK_BUCKETS = 2048;
    private static final long DIAGNOSTICS_INTERVAL_NANOS = 250_000_000L;
    private static final long ENGINE_INTERVAL_NANOS = 80_000_000L;
    private static final String NO_DIAGNOSTICS = "Buffer —  ·  Queued —  ·  Render —";

    static {
        CUTS.put("1/4", 1.0);
        CUTS.put("1/8", 0.5);
        CUTS.put("1/16", 0.25);
    }

    private final Session session = new Session();
    private final Playback playback;
    private final AnimationTimer animation = frames();
    private final Runnable switchBox;
    private final Button showcaseButton = new Button();
    private Scene scene;
    private ShowcaseBar tour;
    private Showcase.Cue cue;
    private PanelKnob cutoff;
    private double originalCutoff;
    private Strip stutter, scatter;
    private Part selected = new Part.DrumRow(0);
    // the drum row the drums chip goes back to, so leaving the drums for a melody does not lose it
    private int drumRow;
    // the page of sixteen shown while the jam is stopped, turned with the arrows; while it plays,
    // the page is the one the playhead is on
    private int viewPage;
    // the slice of the selected loop picked on the screen, which a pad then plays; -1 for none
    private int chosenSlice = -1;
    // where the last loop came from, which is where the next chooser opens
    private Path loopFolder;
    private final Path defaultLoops;
    // the next MIDI chooser opens where the last import came from
    private Path midiFolder;
    private Path drumFolder;
    private Path projectFile;
    private final SampleBank defaultDrumKit;
    private SampleBank chosenDrumKit;
    // each loop's waveform as the screen draws it, worked out once per recording
    private final Map<Sample, float[]> peaks = new IdentityHashMap<>();

    private final Screen screen = new Screen(this::turnPage);
    private final Pads pads = new Pads(INSIDE, this::pressed, this::otherPressed);
    private final HBox chips = new HBox(8);
    private final MenuButton addDrum = new MenuButton("+ drum");
    private final ScrollPane trackScroll = new ScrollPane(chips);
    private final GridPane knobs = new GridPane();
    // a melody's pages, over the knobs they change
    private final HBox pageTabs = new HBox(6);
    private final Button play = new Button();
    private final Menu audioBuffer = new Menu("Audio buffer");
    private final Label status = new Label("stopped");
    private final Label audioDiagnostics = new Label(NO_DIAGNOSTICS);
    private AudioEngine.AudioDiagnostics readings;
    private final ScopeView scope = new ScopeView(INSIDE, VIEW_HEIGHT);
    private final Tempo tempo = new Tempo(Strip.HEIGHT, next -> {
        session.setBpm(next);
        shown = "";
    });
    private final List<Strip> strips = new ArrayList<>();
    private FxPad fxPad;
    private MixerView mixer;
    private EngineView engineView;
    private final Map<View, Node> panels = new EnumMap<>(View.class);
    private final Map<View, ToggleButton> tabs = new EnumMap<>(View.class);
    private ScatterTiming scatterTiming = ScatterTiming.DEFAULT;
    private View view = View.INSTRUMENT;
    // the knobs' second page, printed in orange under each of them; latched, not held: a mouse
    // cannot hold one button and turn a knob at the same time
    private final Button shift = new Button("shift");
    private boolean shifted;
    private final HBox synthControls = new HBox(6);
    /** A melody's knob pages, in the order the signal meets them. */
    private enum SynthPage { OSC, FILTER, ENV, FX }
    private SynthPage synthPage = SynthPage.FILTER;
    private final Map<SynthPage, ToggleButton> synthPages = new EnumMap<>(SynthPage.class);
    // whether the knobs shown have a second layer for shift to reach
    private boolean layered = true;
    private final ToggleButton nova = new ToggleButton("A · Novasaw");
    private final ToggleButton wah = new ToggleButton("B · WahSynth");
    // what was last drawn, so a frame that changes nothing draws nothing
    private String shown = "";

    Box(SampleBank kit, WavTape tape, Path defaultLoops, Runnable switchBox) {
        this.switchBox = switchBox;
        this.defaultLoops = defaultLoops;
        defaultDrumKit = kit;
        chosenDrumKit = kit;
        AudioEngine engine = new AudioEngine(defaultDrumKit);
        if (tape != null) engine.recordTo(tape);
        playback = new Playback(engine, session::jam);
    }

    void open(Path config) throws Exception {
        if (config != null) {
            SampleBank kit = session.open(config);
            projectFile = config.toAbsolutePath().normalize();
            drumFolder = session.drumSamplesFolder();
            if (kit != null) playback.useDrumKit(chosenDrumKit = kit);
        } else {
            session.startEmpty();
        }

        buildScene();
    }

    AudioEngine.OutputBuffer buffer() {
        return playback.outputBuffer();
    }

    void showcase(Stage stage, AudioEngine.OutputBuffer buffer) throws LineUnavailableException {
        tour = new ShowcaseBar(this::takeOver);
        DemoJam.startIn(session);
        playback.setOutputBuffer(buffer);
        new Showcase(0).mix(session);
        buildScene();
        show(stage);
        playback.play();
        showTransport();
    }

    private void buildScene() {
        scene = new Scene(layout());
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (touring() && event.getCode() == KeyCode.ESCAPE) {
                switchBox.run();
                event.consume();
            } else if (event.getCode() == KeyCode.SPACE) {
                togglePlayback();
                event.consume();
            } else {
                takeOver();
                if (event.getCode() != KeyCode.TAB || view != View.INSTRUMENT) return;
                // Tab, since Shift on the keyboard already turns a knob in fine steps; on a page
                // with nothing under shift it does nothing, rather than move the focus about
                if (layered) toggleShift();
                event.consume();
            }
        });
        if (tour != null) {
            scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
                if (!touring()) return;
                for (Node node = event.getTarget() instanceof Node n ? n : null; node != null; node = node.getParent()) {
                    if (node == play || node == showcaseButton || node == tour) return;
                }
                takeOver();
            });
            scene.addEventFilter(ScrollEvent.SCROLL, event -> takeOver());
        }
        // a handler rather than a filter: a knob with focus keeps its arrows to itself
        scene.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (view != View.INSTRUMENT) return;
            if (selected instanceof Part.DrumRow(int row)
                    && (event.getCode() == KeyCode.UP || event.getCode() == KeyCode.DOWN)) {
                int next = row + (event.getCode() == KeyCode.UP ? -1 : 1);
                if (next >= 0 && next < session.rows().size()) {
                    select(new Part.DrumRow(next));
                }
                event.consume();
            } else if (event.getCode() == KeyCode.LEFT || event.getCode() == KeyCode.RIGHT) {
                turnPage(event.getCode() == KeyCode.RIGHT ? 1 : -1);
                event.consume();
            }
        });
        pads.setDragging(this::dragged, this::dropped);
        refreshJamView();
    }

    void show(Stage stage) {
        stage.setScene(scene);
        stage.setTitle(projectFile == null ? "Groovebox" : "Groovebox · " + projectFile.getFileName());
        animation.start();
    }

    void suspend() {
        animation.stop();
        releaseEffects();
        playback.silence();
        showTransport();
    }

    void close() {
        animation.stop();
        releaseEffects();
        playback.close();
    }

    private boolean touring() {
        return tour != null && tour.isVisible();
    }

    private void takeOver() {
        if (!touring()) return;
        releaseEffects();
        tour.setVisible(false);
        tour.setManaged(false);
        showView(view);
    }

    private void perform(Showcase score) {
        score.mix(session);
        if (score.cue() != cue) {
            if (cue == Showcase.Cue.SYNTH) cutoff.setValue(originalCutoff);
            releaseEffects();
            cue = score.cue();
            switch (cue) {
                case DRUMS -> showView(View.INSTRUMENT);
                case BASS_IN -> introduce(Showcase.BASS);
                case PAD_IN -> introduce(Showcase.PAD);
                case LEAD_IN -> introduce(Showcase.LEAD);
                case SYNTH -> {
                    // the page the cutoff is played from, whatever was left showing
                    synthPage = SynthPage.FILTER;
                    select(new Part.Melody(Showcase.LEAD));
                    originalCutoff = cutoff.value();
                    showView(View.INSTRUMENT);
                }
                case XY, STUTTER, SCATTER -> showView(View.EFFECTS);
                case SCOPE -> showView(View.SCOPE);
                case ENGINE, JAVA -> {
                    engineView.showCode(cue == Showcase.Cue.JAVA);
                    if (view != View.ENGINE) showView(View.ENGINE);
                }
                case MIX -> showView(View.MIXER);
                case END -> {
                    switchBox.run();
                    return;
                }
            }
        }
        tour.show(score, session.bpm());
        double sweep = score.sweep();
        switch (cue) {
            case SYNTH -> cutoff.setValue(originalCutoff * Math.pow(7, sweep));
            case XY -> fxPad.perform(0.5 - 0.34 * sweep, 0.55 * sweep);
            case STUTTER -> stutter.perform(score.beat() < cue.start + 1 ? 2 : 1);
            case SCATTER -> scatter.perform(score.beat() < cue.start + 4 ? 1 : 2);
            case SCOPE -> fxPad.perform(0.5 - 0.39 * sweep, 0);
            default -> { }
        }
    }

    private void introduce(int track) {
        select(new Part.Melody(track));
        if (view != View.MIXER) showView(View.MIXER);
    }

    // ---- what a hand does

    private void togglePlayback() {
        if (touring()) {
            switchBox.run();
            return;
        }
        if (playback.playing()) {
            releaseEffects();
            playback.stop();
        } else {
            try {
                playback.play();
            } catch (Exception failure) {
                showError(failure);
            }
        }
        showTransport();
    }

    /** A pad pressed: a drum row's step cycles through its accents, a melody's note sounds. */
    private void pressed(int pad) {
        double beat = beat();
        switch (selected) {
            case Part.DrumRow(int row) -> {
                GridRow shownRow = session.rows().get(row);
                int step = Steps.page(shownRow, beat) * Steps.PADS + pad;
                if (step < shownRow.accents().length) {
                    session.cycleAccent(row, step);
                    // a pad is played, not written: heard in this pass of the loop, not the next
                    playback.takeNow();
                    shown = "";
                }
            }
            case Part.Melody(int track) -> {
                if (!(session.tracks().get(track) instanceof StudioTrack.Melody melody)
                        || melody.instrument() == null) {
                    return;
                }
                double start = melodyBar(beat) * (double) Session.BEATS_PER_BAR + pad * Steps.PAD_BEATS;
                for (Note note : session.notesOf(melody.source(), session.loopBeats())) {
                    if (note.beat() >= start - 1e-9 && note.beat() < start + Steps.PAD_BEATS - 1e-9
                            && Steps.pitchOf(note) >= 0) {
                        audition(melody.instrument(), Steps.pitchOf(note), note.velocity());
                    }
                }
            }
            case Part.Loop(int track) -> {
                StudioTrack.Loop loop = loopAt(track);
                List<Integer> order = loop.slicing().order();
                int step = loopPage(loop, beat) * Steps.PADS + pad;
                if (step >= order.size()) {
                    return;
                }
                int now = order.get(step);
                // the slice picked on the screen, and pressed again the step's own; with none
                // picked, the next slice round
                int next = chosenSlice >= 0 ? (now == chosenSlice ? step : chosenSlice)
                        : now < 0 ? step : (now + 1) % loop.slicing().count();
                changeStep(track, loop, step, next);
            }
        }
    }

    /**
     * The other button on a pad: a drum row's step emptied, a loop's step made a rest - or given
     * back its own slice, when it is one already. A melody's pads only sound.
     */
    private void otherPressed(int pad) {
        double beat = beat();
        switch (selected) {
            case Part.DrumRow(int row) -> {
                GridRow shownRow = session.rows().get(row);
                int step = Steps.page(shownRow, beat) * Steps.PADS + pad;
                if (step < shownRow.accents().length && shownRow.accents()[step] > 0) {
                    session.remember();
                    session.changeRow(row, r -> r.withAccent(step, 0));
                    playback.takeNow();
                    shown = "";
                }
            }
            case Part.Loop(int track) -> {
                StudioTrack.Loop loop = loopAt(track);
                int step = loopPage(loop, beat) * Steps.PADS + pad;
                if (step < loop.slicing().order().size()) {
                    changeStep(track, loop, step, loop.slicing().order().get(step) < 0 ? step : -1);
                }
            }
            case Part.Melody melody -> {
            }
        }
    }

    /** The slice a pad of the selected loop carries when dragged; nothing to drag on another view. */
    private int dragged(int pad) {
        if (!(selected instanceof Part.Loop(int track))) {
            return Pads.NOTHING;
        }
        StudioTrack.Loop loop = loopAt(track);
        int step = loopPage(loop, beat()) * Steps.PADS + pad;
        return step < loop.slicing().order().size() ? loop.slicing().order().get(step) : Pads.NOTHING;
    }

    /** A slice dropped on a pad of the selected loop: that step plays it from now on. */
    private void dropped(int pad, int slice) {
        if (!(selected instanceof Part.Loop(int track))) {
            return;
        }
        StudioTrack.Loop loop = loopAt(track);
        int step = loopPage(loop, beat()) * Steps.PADS + pad;
        if (step < loop.slicing().order().size()) {
            changeStep(track, loop, step, slice);
        }
    }

    /** A loop's step given another slice: heard in this pass, like a drum's pad. */
    private void changeStep(int track, StudioTrack.Loop loop, int step, int slice) {
        session.changeLoop(track, loop.cutInto(loop.slicing().with(step, slice)));
        playback.takeNow();
        shown = "";
    }

    /** A loop cut again into slices {@code beats} long, keeping its order where it still fits. */
    private void recut(int track, double beats) {
        StudioTrack.Loop loop = loopAt(track);
        if (loop.slicing().beats() == beats) {
            return;
        }
        session.changeLoop(track, loop.cutInto(StudioTrack.Slicing.of(loop.audio(), beats, true,
                passBeats(loop), loop.slicing().order())));
        playback.takeNow();
        chosenSlice = -1;
        viewPage = 0;
        shown = "";
    }

    /** A slice heard on its own, at the rate and through the channel it plays at in the jam. */
    private void trySlice(StudioTrack.Loop loop, int slice) {
        List<Integer> starts = loop.slicing().starts();
        int from = starts.get(slice);
        int until = slice + 1 < starts.size() ? starts.get(slice + 1) : loop.audio().frameCount();
        double passFrames = passBeats(loop) * 60.0 / session.bpm() * AudioEngine.DEFAULT_SAMPLE_RATE;
        try {
            playback.listening().audition(loop.audio(), from, until, loop.audio().frameCount() / passFrames,
                    0.9f, loop.channel());
        } catch (Exception failure) {
            showError(failure);
        }
    }

    /** "+ loop": a recording chosen from the disk, added as a track cut into eighths. */
    private void chooseLoop(Node owner) {
        Path file = pickLoop(owner);
        if (file != null) {
            addLoop(file);
        }
    }

    /** One chosen part per file, previewed and auditioned before any tracks are added. */
    private void chooseMidi(Node owner) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Add tracks from MIDI files");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("MIDI files", "*.mid", "*.midi"));
        if (midiFolder != null && Files.isDirectory(midiFolder)) {
            chooser.setInitialDirectory(midiFolder.toFile());
        }
        List<File> chosen = chooser.showOpenMultipleDialog(owner.getScene().getWindow());
        if (chosen == null || chosen.isEmpty()) {
            return;
        }
        boolean[] paused = {false};
        try {
            List<Path> files = chosen.stream().map(file -> file.toPath().toAbsolutePath().normalize()).toList();
            List<MidiWindow> selections = new ArrayList<>();
            double jamBars = session.bars();
            for (Path file : files) {
                List<MidiPart> parts = session.midiParts(file);
                if (parts.isEmpty()) throw new IllegalArgumentException("No tracks with notes in " + file.getFileName());
                var edit = MidiLoopDialog.createImport(owner.getScene().getWindow(),
                        new MidiWindow(file, parts.getFirst().trackIndex(), 0), parts, jamBars,
                        session.sequenceOf(file), session.bpm(), session.newMelody().instrument().synth(),
                        () -> {
                            if (playback.playing()) {
                                playback.stop();
                                paused[0] = true;
                                showTransport();
                            }
                        }).showAndWait();
                if (edit.isEmpty()) return;
                selections.add(edit.get().window());
                jamBars = edit.get().jamBars();
            }
            double nextBars = jamBars;
            session.changing(() -> {
                try {
                    session.addMidiWindows(selections);
                    session.setBars(nextBars);
                } catch (Exception failure) {
                    throw new IllegalArgumentException(failure.getMessage(), failure);
                }
            });
            midiFolder = files.getFirst().getParent();
            playback.takeNow();
            select(new Part.Melody(session.tracks().selectedIndex()));
            Platform.runLater(() -> trackScroll.setHvalue(1));
        } catch (Exception failure) {
            showError(failure);
        } finally {
            if (paused[0]) {
                try {
                    playback.play();
                    showTransport();
                } catch (Exception failure) {
                    showError(failure);
                }
            }
        }
    }

    /** A loop's other recording: the same track, its channel and its cut, playing something else. */
    private void changeLoopFile(Node owner, int track) {
        Path file = pickLoop(owner);
        if (file == null) {
            return;
        }
        try {
            session.changeLoopFile(track, file);
            loopFolder = file.getParent();
            playback.takeNow();
            chosenSlice = -1;
            viewPage = 0;
            select(new Part.Loop(track));
        } catch (Exception failure) {
            showError(failure);
        }
    }

    /** A MIDI part's source and bars chosen together, heard in the pass already under way. */
    private void chooseMidiWindow(Node owner, int track) {
        if (!(session.tracks().get(track) instanceof StudioTrack.Melody melody) || melody.window() == null) {
            return;
        }
        boolean[] paused = {false};
        try {
            MidiLoopDialog.create(owner.getScene().getWindow(), melody.window(),
                    session.midiParts(melody.window().file()), session.bars(),
                    session.sequenceOf(melody.window().file()), session.bpm(),
                    melody.instrument() == null ? Sounds.resolveSynth(DemoJam.LEAD_SYNTH) : melody.instrument().copy().synth(),
                    () -> {
                        if (playback.playing()) {
                            playback.stop();
                            paused[0] = true;
                            showTransport();
                        }
                    }).showAndWait().ifPresent(edit -> {
                session.changing(() -> {
                    try {
                        session.changeMidiWindow(track, edit.window());
                    } catch (Exception failure) {
                        throw new IllegalArgumentException(failure.getMessage(), failure);
                    }
                    session.setBars(edit.jamBars());
                });
                playback.takeNow();
                viewPage = 0;
                select(new Part.Melody(track));
            });
        } catch (Exception failure) {
            showError(failure);
        } finally {
            if (paused[0]) {
                try {
                    playback.play();
                    showTransport();
                } catch (Exception failure) {
                    showError(failure);
                }
            }
        }
    }

    /** A recording chosen from the disk; null when the chooser was closed with nothing picked. */
    private Path pickLoop(Node owner) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("A loop to play in time with the jam");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Audio files", "*.wav", "*.aif", "*.aiff", "*.au"));
        File start = loopsFolder();
        if (start != null) {
            chooser.setInitialDirectory(start);
        }
        File chosen = chooser.showOpenDialog(owner.getScene().getWindow());
        return chosen == null ? null : chosen.toPath().toAbsolutePath().normalize();
    }

    /** A track taken out, heard gone at once: the box goes back to the drums. */
    private void removeTrack(int track) {
        session.removeTrack(track);
        playback.takeNow();
        select(new Part.DrumRow(drumRow));
    }

    /** The grid drawn from another of the jams' drum patterns, heard from now on. */
    private void usePattern(String name) {
        session.usePattern(name);
        playback.takeNow();
        drumRow = 0;
        select(new Part.DrumRow(0));
    }

    /**
     * A loop added and picked, heard from where the jam is now rather than from its next loop. It
     * comes cut into eighths, played as recorded, so the pads have its slices to put in another
     * order from the start.
     */
    void addLoop(Path file) {
        try {
            StudioTrack.Loop loop = session.newLoop(file);
            loop = loop.cutInto(StudioTrack.Slicing.of(loop.audio(), FIRST_CUT, true, passBeats(loop), List.of()));
            session.addTrack(loop);
            loopFolder = file.getParent();
            playback.takeNow();
            select(new Part.Loop(session.tracks().size() - 1));
        } catch (Exception failure) {
            showError(failure);
        }
    }

    /**
     * Where the loop chooser opens: where the last loop came from, {@code --loops <dir>}, the jam's
     * {@code loopsFolder}, or loops/.
     */
    private File loopsFolder() {
        List<Path> where = new ArrayList<>();
        if (loopFolder != null) {
            where.add(loopFolder);
        }
        if (defaultLoops != null) where.add(defaultLoops);
        if (session.config() != null && session.config().loopsFolder() != null) {
            where.add(session.config().loopsFolder());
        }
        where.add(Path.of("loops").toAbsolutePath());
        return where.stream().filter(Files::isDirectory).findFirst().map(Path::toFile).orElse(null);
    }

    /** The slice of the selected loop drawn at {@code x} on the screen; -1 for none, or another view. */
    private int sliceOnScreen(double x) {
        if (!(selected instanceof Part.Loop(int track))) {
            return -1;
        }
        StudioTrack.Loop loop = loopAt(track);
        return Screen.loopSliceAt(x, loopPage(loop, beat()), loop.slicing().order().size(),
                loop.audio().frameCount(), loop.slicing().starts());
    }

    private StudioTrack.Loop loopAt(int track) {
        return (StudioTrack.Loop) session.tracks().get(track);
    }

    private static double passBeats(StudioTrack.Loop loop) {
        return loop.bars() * Session.BEATS_PER_BAR;
    }

    /** The page of a loop's steps on the pads: the playhead's while it plays, the arrows' while not. */
    private int loopPage(StudioTrack.Loop loop, double beat) {
        int count = loop.slicing().order().size();
        int step = Steps.loopStep(beat, passBeats(loop), count);
        return step >= 0 ? step / Steps.PADS : Math.min(viewPage, Steps.pages(count) - 1);
    }

    /** The bar of the melody on the pads: the playhead's while it plays, the arrows' while not. */
    private int melodyBar(double beat) {
        int bars = melodyBars();
        return beat >= 0 ? Steps.bar(beat) % bars : Math.min(viewPage, bars - 1);
    }

    private int melodyBars() {
        return Math.max(1, (int) Math.ceil(session.bars()));
    }

    private void turnPage(int direction) {
        if (view != View.INSTRUMENT || playback.playing()) return;
        int lastPage = switch (selected) {
            case Part.Melody ignored -> melodyBars() - 1;
            case Part.Loop(int track) -> Steps.pages(loopAt(track).slicing().order().size()) - 1;
            case Part.DrumRow ignored -> 0;
        };
        viewPage = Math.clamp(Math.min(viewPage, lastPage) + direction, 0, lastPage);
        shown = "";
    }

    private void audition(Instrument instrument, int pitch, float velocity) {
        try {
            playback.listening().audition(instrument.synth(), pitch, AUDITION_SECONDS, velocity);
        } catch (Exception failure) {
            showError(failure);
        }
    }

    private void showNoteMenu(Node owner, Note note, double screenX, double screenY) {
        Part part = selected;
        MenuItem remove = new MenuItem("Delete note");
        remove.setOnAction(event -> deleteMelodyNotes(part, note, false));
        MenuItem removeByLength = new MenuItem("Delete notes of this length or longer");
        removeByLength.setOnAction(event -> deleteMelodyNotes(part, note, true));
        new ContextMenu(remove, removeByLength).show(owner, screenX, screenY);
    }

    private void showDrumRowMenu(Node owner, int row, double screenX, double screenY) {
        MenuItem remove = new MenuItem("Delete drum row");
        remove.setDisable(playback.playing() || session.rows().size() <= 1);
        remove.setOnAction(event -> {
            if (selected instanceof Part.DrumRow && !playback.playing() && session.removeDrumRow(row)) {
                select(new Part.DrumRow(Math.min(row, session.rows().size() - 1)));
            }
        });
        new ContextMenu(remove).show(owner, screenX, screenY);
    }

    private void deleteMelodyNotes(Part part, Note note, boolean atLeastAsLong) {
        if (selected.equals(part) && !playback.playing() && session.removeMelodyNotes(note, atLeastAsLong)) {
            shown = "";
        }
    }

    /** A chip or a drum row picked: the screen, the pads and the knobs are about it from now on. */
    private void select(Part next) {
        if (!next.equals(selected)) {
            viewPage = 0;
            chosenSlice = -1;
        }
        selected = next;
        switch (next) {
            case Part.Melody(int track) -> session.tracks().select(track);
            case Part.Loop(int track) -> session.tracks().select(track);
            case Part.DrumRow ignored -> {
                for (int i = 0; i < session.tracks().size(); i++) {
                    if (session.tracks().get(i) instanceof StudioTrack.Drums) {
                        session.tracks().select(i);
                        break;
                    }
                }
            }
        }
        if (next instanceof Part.DrumRow(int row)) {
            drumRow = row;
        }
        showChips();
        showKnobs();
        shown = "";
    }

    // ---- drawing

    /** Every frame: the screen and the pads, redrawn when what they show has moved. */
    private AnimationTimer frames() {
        return new AnimationTimer() {
            private long diagnosticsUpdatedAt;

            @Override
            public void handle(long now) {
                if (view == View.MIXER) mixer.refresh(playback.live() == null ? MixLevels.SILENT : playback.live().levels());
                if (playback.live() != null && playback.live().failure().isPresent()) {
                    Throwable failure = playback.live().failure().get();
                    togglePlayback();
                    showError(failure);
                    return;
                }
                if (touring()) {
                    perform(new Showcase(playback.live().playedSeconds() * session.bpm() / 60));
                    if (cue == Showcase.Cue.END) return;
                }
                long interval = view == View.ENGINE ? ENGINE_INTERVAL_NANOS : DIAGNOSTICS_INTERVAL_NANOS;
                if (now - diagnosticsUpdatedAt >= interval) {
                    refreshAudioDiagnostics();
                    diagnosticsUpdatedAt = now;
                }
                double beat = beat();
                if (view == View.SCOPE) scope.refresh(beat);
                if (view == View.ENGINE) engineView.refresh(now, beat, readings);
                // a melody's playhead moves within a pad, so it is drawn every frame while it plays
                String key = selected + " " + (!(selected instanceof Part.DrumRow) && beat >= 0
                        ? String.valueOf(beat) : Steps.sixteenth(beat) + " " + Steps.bar(beat));
                if (key.equals(shown)) {
                    return;
                }
                shown = key;
                draw(beat);
            }
        };
    }

    private void refreshAudioDiagnostics() {
        var live = playback.live();
        readings = live == null ? null : live.diagnostics();
        if (readings == null) {
            audioDiagnostics.setText(NO_DIAGNOSTICS);
            return;
        }
        String render = Double.isNaN(readings.renderMillis()) ? "—"
                : String.format(Locale.ROOT, "%.2f ms", readings.renderMillis());
        audioDiagnostics.setText(String.format(Locale.ROOT,
                "Buffer %d frames / %.1f ms  ·  Queued ~%.1f ms  ·  Render %s",
                readings.bufferFrames(), readings.bufferMillis(), readings.queuedMillis(), render));
    }

    private void draw(double beat) {
        switch (selected) {
            case Part.DrumRow(int row) -> {
                List<GridRow> rows = session.rows();
                screen.drawDrums(rows, row, beat);
                GridRow shownRow = rows.get(row);
                int page = Steps.page(shownRow, beat);
                Pads.Pad[] shownPads = new Pads.Pad[Steps.PADS];
                for (int pad = 0; pad < Steps.PADS; pad++) {
                    int step = page * Steps.PADS + pad;
                    float accent = step < shownRow.accents().length ? shownRow.accents()[step] : -1;
                    shownPads[pad] = accent < 0 ? Pads.Pad.OFF
                            : accent == 0 ? Pads.Pad.EMPTY : Pads.Pad.hit("", accent);
                }
                pads.show(shownPads);
                int current = Steps.current(shownRow, beat);
                pads.light(current < 0 || current / Steps.PADS != page ? -1 : current % Steps.PADS);
            }
            case Part.Melody(int track) -> {
                StudioTrack.Melody melody = (StudioTrack.Melody) session.tracks().get(track);
                List<Note> line = session.notesOf(melody.source(), session.loopBeats());
                int bar = melodyBar(beat);
                screen.drawMelody(melody.name(), session.scale(), line, bar, melodyBars(),
                        beat < 0 ? -1 : beat % session.loopBeats(), playback.playing());
                pads.show(Steps.melody(line, bar));
                pads.light(Steps.sixteenth(beat));
            }
            case Part.Loop(int track) -> {
                StudioTrack.Loop loop = loopAt(track);
                StudioTrack.Slicing slicing = loop.slicing();
                int page = loopPage(loop, beat);
                int current = Steps.loopStep(beat, passBeats(loop), slicing.order().size());
                float[] shownPeaks = peaks.computeIfAbsent(loop.audio(), audio -> Screen.peaks(audio, PEAK_BUCKETS));
                screen.drawLoop(loop.name(), cutName(slicing.beats()), shownPeaks, loop.audio().frameCount(),
                        slicing.starts(), slicing.order(), page, current, chosenSlice,
                        beat < 0 ? -1 : beat % passBeats(loop) / passBeats(loop));
                pads.show(Steps.loop(slicing.order(), page));
                pads.light(current >= 0 && current / Steps.PADS == page ? current % Steps.PADS : -1);
            }
        }
        var position = playback.live() == null ? null : playback.live().position();
        status.setText(position == null ? "stopped" : String.format(Locale.ROOT, "bar %d of %d",
                (int) (position.beat() / Session.BEATS_PER_BAR) + 1,
                (int) Math.ceil(position.lengthBeats() / Session.BEATS_PER_BAR)));
    }

    /** Where the jam is, in beats from the top of its loop; -1 while it is stopped. */
    private double beat() {
        var live = playback.live();
        var position = live == null ? null : live.position();
        return position == null ? -1 : position.beat();
    }

    private void showTransport() {
        shown = "";
        boolean playing = playback.playing();
        audioBuffer.setDisable(playing);
        refreshAudioDiagnostics();
        if (playing) playback.live().scatterTiming(scatterTiming);
        scope.observe(view == View.SCOPE ? playback.live() : null);
        if (view == View.ENGINE) engineView.observe(playback.live());
        play.setGraphic(playing ? Glyph.stop(15, Color.WHITE) : Glyph.play(17, Color.WHITE));
        play.setStyle("-fx-background-color: " + (playing ? "#a63d1d" : Look.PLAY)
                + "; -fx-background-radius: 10; -fx-padding: 0; -fx-cursor: hand;");
    }

    private void showChips() {
        addDrum.setVisible(selected instanceof Part.DrumRow);
        chips.getChildren().clear();
        for (int track = 0; track < session.tracks().size(); track++) {
            String name = session.tracks().get(track).name().toLowerCase(Locale.ROOT);
            switch (session.tracks().get(track)) {
                case StudioTrack.Drums drums -> chips.getChildren().add(
                        chip(name, new Part.DrumRow(drumRow), selected instanceof Part.DrumRow, track));
                case StudioTrack.Melody melody -> {
                    Part part = new Part.Melody(track);
                    chips.getChildren().add(chip(name, part, part.equals(selected), track));
                }
                case StudioTrack.Loop loop -> {
                    Part part = new Part.Loop(track);
                    chips.getChildren().add(chip(name, part, part.equals(selected), track));
                }
            }
        }
    }

    /** The tracks scroll within the box, with the add and import controls always in reach. */
    private Node trackBar() {
        ScrollPane scroll = trackScroll;
        scroll.setFitToHeight(true);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setMinWidth(0);
        scroll.setPrefHeight(52);
        scroll.setStyle("-fx-background: " + Look.web(Look.BODY)
                + "; -fx-background-color: transparent; -fx-padding: 0;");
        HBox.setHgrow(scroll, Priority.ALWAYS);
        Button midi = addTrackButton("+ MIDI");
        midi.setTooltip(new Tooltip("Choose MIDI files, then select the track and range to add"));
        midi.setOnAction(event -> chooseMidi(midi));
        Button loop = addTrackButton("+ loop");
        loop.setOnAction(event -> chooseLoop(loop));
        addDrum.managedProperty().bind(addDrum.visibleProperty());
        addDrum.setMinWidth(Region.USE_PREF_SIZE);
        addDrum.setStyle("-fx-background-radius: 14; -fx-font-size: 13px; -fx-cursor: hand;");
        addDrum.setAccessibleText("Add drum row");
        for (Drum drum : Drum.values()) {
            MenuItem sound = new MenuItem(switch (drum) {
                case KICK -> "Kick";
                case FAT_KICK -> "Fat kick";
                case SNARE -> "Snare";
                case CLOSED_HAT -> "Closed hi-hat";
                case OPEN_HAT -> "Open hi-hat";
                case CLAP -> "Clap";
            });
            sound.setOnAction(event -> {
                int row = session.addDrumRow(drum);
                playback.takeNow();
                select(new Part.DrumRow(row));
            });
            addDrum.getItems().add(sound);
        }
        HBox bar = new HBox(8, scroll, addDrum, midi, loop);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private static Button addTrackButton(String text) {
        Button add = new Button(text);
        add.setFocusTraversable(false);
        add.setMinWidth(Region.USE_PREF_SIZE);
        add.setStyle("-fx-background-color: transparent; -fx-border-color: " + Look.web(Look.BODY_EDGE)
                + "; -fx-border-radius: 14; -fx-text-fill: " + Look.CHIP_OFF_TEXT + "; -fx-padding: 3 14 3 14;"
                + " -fx-font-size: 13px; -fx-cursor: hand;");
        return add;
    }

    private static String cutName(double beats) {
        return CUTS.entrySet().stream().filter(cut -> cut.getValue() == beats).map(Map.Entry::getKey)
                .findFirst().orElse("uncut");
    }

    /**
     * A track's chip picks its instrument. A track not heard because of the mixer shows it
     * by its chip fading, while volume, mute and solo are adjusted in the mixer.
     */
    private Node chip(String name, Part part, boolean on, int track) {
        Button chip = new Button(name);
        chip.setFocusTraversable(false);
        chip.setContextMenu(trackMenu(chip, track));
        Tooltip.install(chip, new Tooltip("Right-click to change or remove"));
        chip.setStyle("-fx-background-color: " + (on ? Look.CHIP_ON : Look.CHIP_OFF) + "; -fx-text-fill: "
                + (on ? Look.CHIP_ON_TEXT : Look.CHIP_OFF_TEXT) + "; -fx-background-radius: 14;"
                + " -fx-padding: 3 16 3 16; -fx-font-size: 13px; -fx-cursor: hand;");
        chip.setOpacity(session.heard(track) ? 1.0 : 0.45);
        chip.setOnAction(event -> select(part));
        return chip;
    }

    /**
     * What a track's chip offers on its other button: the drums another pattern; a melody another
     * sound, or to go; a loop another recording, or to go.
     */
    private ContextMenu trackMenu(Node chip, int track) {
        ContextMenu menu = new ContextMenu();
        switch (session.tracks().get(track)) {
            case StudioTrack.Drums drums -> {
                Menu patterns = new Menu("Pattern");
                for (String name : Session.patternNames()) {
                    MenuItem pattern = new MenuItem(name);
                    pattern.setOnAction(event -> usePattern(name));
                    patterns.getItems().add(pattern);
                }
                menu.getItems().add(patterns);
            }
            case StudioTrack.Melody melody -> {
                if (melody.window() != null) {
                    MenuItem range = new MenuItem("MIDI loop...");
                    range.setOnAction(event -> chooseMidiWindow(chip, track));
                    menu.getItems().add(range);
                }
                Menu sounds = new Menu("Sound");
                sounds.setDisable(melody.instrument() == null || !melody.instrument().playable());
                ToggleGroup chosen = new ToggleGroup();
                for (String name : Sounds.synthNames()) {
                    RadioMenuItem sound = new RadioMenuItem(name);
                    sound.setToggleGroup(chosen);
                    sound.setSelected(melody.instrument() != null && name.equals(melody.instrument().patch()));
                    sound.setOnAction(event -> {
                        if (melody.instrument() != null && melody.instrument().load(name)) {
                            showKnobs();
                        }
                    });
                    sounds.getItems().add(sound);
                }
                MenuItem remove = new MenuItem("Remove");
                remove.setOnAction(event -> removeTrack(track));
                menu.getItems().addAll(sounds, new SeparatorMenuItem(), remove);
            }
            case StudioTrack.Loop loop -> {
                MenuItem change = new MenuItem("Another loop...");
                change.setOnAction(event -> changeLoopFile(chip, track));
                MenuItem remove = new MenuItem("Remove");
                remove.setOnAction(event -> removeTrack(track));
                menu.getItems().addAll(change, new SeparatorMenuItem(), remove);
            }
        }
        return menu;
    }

    /** One knob of a page: what it is called, and how it is made when it is shown. */
    private record Slot(String name, Supplier<PanelKnob> knob) {
    }

    /**
     * A part's two pages of knobs, two rows to a page, null where a knob has nothing, and a shape
     * page of null where shift has nothing to reach. The sound page
     * is laid out alike for every part - what makes the sound, the filter's cutoff, resonance and
     * envelope, then drive, delay, reverb and crush - so a hand learns one box rather than three;
     * the shape page is what is set once rather than played: the part's own four on top, the
     * echo's time and feedback, the room's size and the duck under the kick below. A melody is
     * the exception: it has more to it than two pages hold, so it has a page of ten for each part
     * of the sound instead, chosen over the knobs; see {@link #melodyPages}.
     */
    private record Pages(List<Slot> sound, List<Slot> shape) {
    }

    /**
     * The selected part's knobs: the sound page, or with shift lit the shape page. Under each knob
     * is printed what it is on the other page, in orange where shift would make it so.
     */
    private void showKnobs() {
        knobs.getChildren().clear();
        showSynthControls();
        Pages pages = switch (selected) {
            case Part.DrumRow(int row) -> drumPages(row);
            case Part.Loop(int track) -> loopPages(track);
            case Part.Melody(int track) -> melodyPages(track);
        };
        layered = pages == null || pages.shape() != null;
        showShiftButton();
        if (pages == null) {
            // a synth from outside the ported patches has no knobs to turn: it plays as it is
            return;
        }
        boolean up = shifted && layered;
        int count = pages.sound().size(), columns = count / 2;
        if (knobs.getColumnConstraints().size() != columns) {
            // even columns, so a knob stays in its place whatever its reading says
            knobs.getColumnConstraints().clear();
            for (int column = 0; column < columns; column++) {
                ColumnConstraints even = new ColumnConstraints();
                even.setPercentWidth(100.0 / columns);
                even.setHalignment(HPos.CENTER);
                knobs.getColumnConstraints().add(even);
            }
        }
        for (int index = 0; index < count; index++) {
            Slot active = (up ? pages.shape() : pages.sound()).get(index);
            Slot other = !layered ? null : (up ? pages.sound() : pages.shape()).get(index);
            // a knob on both layers, as the filter's top row: nothing else for shift to show
            if (other == active) other = null;
            Node dial;
            if (active != null) {
                dial = active.knob().get().node();
            } else {
                // a knob of the same size that is not there, so the grid keeps its places
                dial = StudioPanels.boxKnob(" ", 0, 1, "", 0, 0).node();
                dial.setVisible(false);
            }
            Label printed = new Label(other == null ? " " : other.name());
            printed.setStyle("-fx-font-size: 11px; -fx-text-fill: "
                    + (up ? Look.web(Look.QUIET_INK) : Look.PLAY) + ";");
            // with nothing under shift the line for its name is left out, to make room for the pages
            printed.setVisible(layered);
            printed.setManaged(layered);
            VBox cell = new VBox(0, dial, printed);
            cell.setAlignment(Pos.TOP_CENTER);
            knobs.add(cell, index % columns, index / columns);
        }
    }

    private Instrument selectedSynth() {
        return selected instanceof Part.Melody(int track)
                && session.tracks().get(track) instanceof StudioTrack.Melody melody ? melody.instrument() : null;
    }

    private void showSynthControls() {
        Instrument instrument = selectedSynth();
        boolean visible = view == View.INSTRUMENT && !touring() && instrument != null && instrument.playable();
        synthControls.setVisible(visible);
        synthControls.setManaged(visible);
        pageTabs.setVisible(visible);
        pageTabs.setManaged(visible);
        if (!visible) return;
        boolean compare = "funk".equalsIgnoreCase(instrument.patch());
        boolean reference = instrument.auditioningWah();
        nova.setSelected(!reference);
        wah.setSelected(reference);
        for (ToggleButton button : List.of(nova, wah)) {
            button.setVisible(compare);
            button.setManaged(compare);
            styleViewTab(button);
        }
        synthPages.forEach((page, button) -> {
            button.setSelected(page == synthPage);
            stylePageTab(button);
        });
    }

    /** A synth page's tab, drawn as shift is: lit while its knobs are the ones shown. */
    private static void stylePageTab(ToggleButton tab) {
        tab.setFocusTraversable(false);
        tab.setStyle("-fx-background-color: " + (tab.isSelected() ? Look.PLAY : Look.CHIP_OFF) + "; -fx-text-fill: "
                + (tab.isSelected() ? "white" : Look.CHIP_OFF_TEXT) + "; -fx-background-radius: 8;"
                + " -fx-padding: 3 12 3 12; -fx-font-size: 12px; -fx-cursor: hand;");
    }

    /** The shift button, there only where the knobs shown have something under it. */
    private void showShiftButton() {
        boolean there = view == View.INSTRUMENT && layered;
        shift.setVisible(there);
        shift.setManaged(there);
    }

    private void audition(boolean reference) {
        selectedSynth().auditionWah(reference);
        showSynthControls();
    }

    /** Shift lit or let go: the knobs' other page. */
    private void toggleShift() {
        shifted = !shifted;
        showShift();
        showKnobs();
    }

    private void showShift() {
        shift.setStyle("-fx-background-color: " + (shifted ? Look.PLAY : Look.CHIP_OFF) + "; -fx-text-fill: "
                + (shifted ? "white" : Look.CHIP_OFF_TEXT) + "; -fx-background-radius: 8; -fx-padding: 3 14 3 14;"
                + " -fx-font-size: 12px; -fx-cursor: hand;");
    }

    private Pages drumPages(int row) {
        GridRow shownRow = session.rows().get(row);
        LiveEffects channel = shownRow.channel();
        double decay = shownRow.envelope().decaySeconds();
        List<Slot> sound = new ArrayList<>();
        // the tuning is in the row's notes, so the drums are taken again for it to be heard now
        sound.add(new Slot("tune", () -> knob(StudioPanels.boxBipolarKnob("Tune", -12, 12, "st", 1,
                shownRow.envelope().semitones()), value -> playRow(row, r -> r.tunedTo(value)))));
        sound.addAll(filter(channel));
        sound.add(drive(channel));
        sound.addAll(sends(channel::params, change -> effects(channel, change)));
        List<Slot> shape = new ArrayList<>();
        // the level is the row's track's gain, which the engine follows block by block
        shape.add(new Slot("level", () -> knob(StudioPanels.boxKnob("Level", 0, 1, "", 2, shownRow.gain()),
                value -> session.changeRow(row, r -> r.withGain((float) value)))));
        shape.add(new Slot("accent", () -> knob(StudioPanels.boxKnob("Accent", 0, 1, "", 2,
                shownRow.accentDepth()), value -> playRow(row, r -> r.withAccentDepth((float) value)))));
        // turned all the way up it lets the drum ring as it was recorded, which is where it starts
        shape.add(new Slot("decay", () -> knob(StudioPanels.boxExponentialKnob("Decay", 20, LONGEST_DECAY_MILLIS,
                "ms", 0, decay > 0 ? decay * 1000 : LONGEST_DECAY_MILLIS), value -> playRow(row, r -> r.withDecay(
                value >= LONGEST_DECAY_MILLIS - 0.5 ? 0 : value / 1000)))));
        shape.add(new Slot("attack", () -> knob(StudioPanels.boxExponentialKnob("Attack", 1, 2000, "ms", 0,
                channel.params().filterAttackSeconds() * 1000), value -> effects(channel, e -> e.sweeping(
                e.filterEnvAmountHz(), (float) (value / 1000), e.filterDecaySeconds(), e.filterSustainLevel(),
                e.filterReleaseSeconds())))));
        shape.addAll(details(channel::params, change -> effects(channel, change)));
        return new Pages(sound, shape);
    }

    private Pages loopPages(int track) {
        StudioTrack.Loop loop = loopAt(track);
        LiveEffects channel = loop.channel();
        List<String> cuts = List.copyOf(CUTS.keySet());
        int cut = Math.max(0, cuts.indexOf(cutName(loop.slicing().beats())));
        List<Slot> sound = new ArrayList<>();
        sound.add(new Slot("slice", () -> knob(StudioPanels.boxStepKnob("Slice", cuts, cut),
                value -> recut(track, CUTS.get(cuts.get((int) Math.round(value)))))));
        sound.addAll(filter(channel));
        sound.add(drive(channel));
        sound.addAll(sends(channel::params, change -> effects(channel, change)));
        List<Slot> shape = new ArrayList<>();
        shape.add(new Slot("level", () -> knob(StudioPanels.boxKnob("Level", 0, 1, "", 2, loop.gain()),
                value -> session.setGain(track, (float) value))));
        // how long the filter's sweep takes to fall back after each slice strikes it
        shape.add(new Slot("f.decay", () -> knob(StudioPanels.boxExponentialKnob("F.decay", 10, 3000, "ms", 0,
                channel.params().filterDecaySeconds() * 1000), value -> effects(channel, e -> e.sweeping(
                e.filterEnvAmountHz(), e.filterAttackSeconds(), (float) (value / 1000), e.filterSustainLevel(),
                e.filterReleaseSeconds())))));
        shape.add(null);
        shape.add(null);
        shape.addAll(details(channel::params, change -> effects(channel, change)));
        return new Pages(sound, shape);
    }

    /**
     * A melody's knobs, ten to a page and a page for each part of the sound, in the order the signal
     * meets them: what makes the sound, the filter and the drive around it, the two envelopes one
     * over the other, and the effects. All of them are in sight, so a melody has no shift.
     */
    private Pages melodyPages(int track) {
        StudioTrack.Melody melody = (StudioTrack.Melody) session.tracks().get(track);
        Instrument instrument = melody.instrument();
        if (instrument == null || instrument.setting() == null) {
            return null;
        }
        SynthParams params = instrument.setting().params();
        SynthRouting path = params.routing();
        Consumer<UnaryOperator<SynthRouting>> route = change ->
                synth(instrument, p -> p.withRouting(change.apply(p.routing())));
        Supplier<EffectParams> effects = () -> instrument.setting().effects();
        Consumer<UnaryOperator<EffectParams>> change = turned -> sends(instrument, turned);
        List<String> waves = Arrays.stream(Waveform.values()).map(Waveform::toString).toList();

        Slot wave = new Slot("wave", () -> knob(StudioPanels.boxStepKnob("Wave", waves, params.waveform().ordinal()),
                value -> synth(instrument, p -> p.withWaveform(Waveform.values()[(int) Math.round(value)]))));
        Slot cutoffKnob = new Slot("cutoff", () -> {
            cutoff = StudioPanels.boxExponentialKnob("Cutoff", 40, 12000, "Hz", 0, params.cutoffHz());
            return knob(cutoff, value -> synth(instrument, p -> p.withCutoff((float) value)));
        });
        Slot res = new Slot("res", () -> knob(StudioPanels.boxKnob("Res", 0, 0.95, "", 2, params.resonance()),
                value -> synth(instrument, p -> p.withResonance((float) value))));
        Slot env = new Slot("env", () -> knob(StudioPanels.boxBipolarKnob("Env", -4000, 8000, "Hz", 0,
                params.filterEnvAmountHz()), value -> synth(instrument, p -> p.withFilterEnvAmount((float) value))));
        Slot accent = new Slot("accent", () -> knob(StudioPanels.boxKnob("Accent", 0, 1, "", 2, path.accent()),
                value -> route.accept(r -> r.withAccent((float) value))));
        Slot drive = new Slot("drive", () -> knob(StudioPanels.boxKnob("Drive", 0, 2, "", 2, params.drive()),
                value -> synth(instrument, p -> p.withDrive((float) value))));

        Slot voices = new Slot("voices", () -> knob(StudioPanels.boxKnob("Voices", 1, 7, "", 0, params.unisonVoices()),
                value -> synth(instrument, p -> p.withVoices((int) Math.round(value)))));
        Slot detune = new Slot("detune", () -> knob(StudioPanels.boxKnob("Detune", 0, 60, "ct", 1, params.detuneCents()),
                value -> synth(instrument, p -> p.withDetune((float) value))));
        Slot sub = new Slot("sub", () -> knob(StudioPanels.boxKnob("Sub", 0, 1, "", 2, params.subLevel()),
                value -> synth(instrument, p -> p.withSub((float) value))));
        Slot second = new Slot("osc 2", () -> knob(StudioPanels.boxBipolarKnob("Osc 2", -24, 24, "st", 0,
                path.interval()), value -> route.accept(r -> r.withInterval((int) Math.round(value)))));
        Slot level = new Slot("level", () -> knob(StudioPanels.boxKnob("Level", 0, 1, "", 2, path.level()),
                value -> route.accept(r -> r.withLevel((float) value))));
        Slot vibrato = new Slot("vibrato", () -> knob(StudioPanels.boxKnob("Vibrato", 0, 50, "ct", 1,
                params.vibratoCents()), value -> synth(instrument, p -> p.withVibrato((float) value))));
        Slot motion = new Slot("motion", () -> knob(StudioPanels.boxKnob("Motion", 0, 1, "", 2, params.motion()),
                value -> synth(instrument, p -> p.withMotion((float) value))));

        Slot type = choice("Type", params.filter(), f -> synth(instrument, p -> p.withFilter(f)));
        Slot key = new Slot("key", () -> knob(StudioPanels.boxKnob("Key", 0, 60, "Hz", 1,
                params.keyTrackHzPerSemitone()), value -> synth(instrument, p -> p.withKeyTrack((float) value))));
        Slot gate = new Slot("gate", () -> knob(StudioPanels.boxKnob("Gate", 1, 100, "%", 0, path.filterGate() * 100),
                value -> route.accept(r -> r.withGate((float) (value / 100)))));
        Slot curve = choice("Curve", path.curve(), next -> route.accept(r -> r.withCurve(next)));
        Slot filterAttack = seconds("F.atk", params.filterAttackSeconds(), instrument, (p, v) ->
                p.withFilterEnvelope(v, p.filterDecaySeconds(), p.filterSustainLevel(), p.filterReleaseSeconds()));
        Slot filterDecay = seconds("F.dec", params.filterDecaySeconds(), instrument, (p, v) ->
                p.withFilterEnvelope(p.filterAttackSeconds(), v, p.filterSustainLevel(), p.filterReleaseSeconds()));
        Slot filterSustain = new Slot("f.sus", () -> knob(StudioPanels.boxKnob("F.sus", 0, 1, "", 2,
                params.filterSustainLevel()), value -> synth(instrument, p -> p.withFilterEnvelope(
                p.filterAttackSeconds(), p.filterDecaySeconds(), (float) value, p.filterReleaseSeconds()))));
        Slot filterRelease = seconds("F.rel", params.filterReleaseSeconds(), instrument, (p, v) ->
                p.withFilterEnvelope(p.filterAttackSeconds(), p.filterDecaySeconds(), p.filterSustainLevel(), v));

        Slot attack = seconds("Attack", params.attackSeconds(), instrument, (p, v) ->
                p.withAmplitudeEnvelope(v, p.decaySeconds(), p.sustainLevel(), p.releaseSeconds()));
        Slot decay = seconds("Decay", params.decaySeconds(), instrument, (p, v) ->
                p.withAmplitudeEnvelope(p.attackSeconds(), v, p.sustainLevel(), p.releaseSeconds()));
        Slot sustain = new Slot("sustain", () -> knob(StudioPanels.boxKnob("Sustain", 0, 1, "", 2,
                params.sustainLevel()), value -> synth(instrument, p -> p.withSustain((float) value))));
        Slot release = new Slot("release", () -> knob(StudioPanels.boxExponentialKnob("Release", 1, 4000, "ms", 0,
                params.releaseSeconds() * 1000), value -> synth(instrument, p -> p.withRelease((float) (value / 1000)))));
        Slot shape = choice("Shape", params.shape(), next -> synth(instrument, p -> p.withShape(next)));
        Slot position = choice("Pos", path.drive(), next -> route.accept(r -> r.withDrive(next)));
        Slot end = choice("End", path.release(), next -> route.accept(r -> r.withRelease(next)));

        List<Slot> sends = sends(effects, change), details = details(effects, change);
        Slot rate = new Slot("rate", () -> knob(StudioPanels.boxExponentialKnob("Rate", 0.1, 12, "Hz", 2,
                Math.max(0.1, params.motionRateHz())), value -> synth(instrument, p -> p.withVibratoRate((float) value))));
        Slot glide = new Slot("glide", () -> knob(StudioPanels.boxExponentialKnob("Glide", 10, 1000, "ms", 0,
                path.glideSeconds() * 1000), value -> route.accept(r -> r.withGlide((float) (value / 1000)))));
        Slot damp = new Slot("damp", () -> knob(StudioPanels.boxKnob("Damp", 0, 1, "", 2,
                effects.get().reverbDamping()), value -> change.accept(e -> e.withReverbDamping((float) value))));
        Slot mode = choice("Mode", effects.get().delayMode(), next -> change.accept(e -> e.withDelayMode(next)));
        Slot tone = new Slot("tone", () -> knob(StudioPanels.boxKnob("Tone", 0, 1, "", 2, effects.get().delayTone()),
                value -> change.accept(e -> e.withDelayTone((float) value))));

        return new Pages(switch (synthPage) {
            case OSC -> List.of(wave, voices, detune, sub, motion, second, level, vibrato, rate, glide);
            case FILTER -> List.of(cutoffKnob, res, env, accent, type, key, gate, drive, shape, position);
            case ENV -> List.of(attack, decay, sustain, release, end,
                    filterAttack, filterDecay, filterSustain, filterRelease, curve);
            case FX -> List.of(sends.get(0), sends.get(1), sends.get(2), details.get(3), tone,
                    details.get(0), details.get(1), details.get(2), damp, mode);
        }, null);
    }

    private static <E extends Enum<E>> Slot choice(String name, E value, Consumer<E> turn) {
        E[] options = value.getDeclaringClass().getEnumConstants();
        List<String> labels = Arrays.stream(options).map(Object::toString).toList();
        return new Slot(name.toLowerCase(Locale.ROOT), () -> knob(StudioPanels.boxStepKnob(name, labels, value.ordinal()),
                v -> turn.accept(options[(int) Math.round(v)])));
    }

    private static Slot seconds(String name, float seconds, Instrument instrument,
                                java.util.function.BiFunction<SynthParams, Float, SynthParams> turn) {
        return new Slot(name.toLowerCase(Locale.ROOT), () -> knob(
                StudioPanels.boxExponentialKnob(name, 1, 4000, "ms", 0, seconds * 1000),
                v -> synth(instrument, p -> turn.apply(p, (float) (v / 1000)))));
    }

    /** A channel's filter, as a drum row and a loop share it: all the way open is no filter at all. */
    private static List<Slot> filter(LiveEffects channel) {
        EffectParams now = channel.params();
        return List.of(
                new Slot("cutoff", () -> knob(StudioPanels.boxExponentialKnob("Cutoff", 40, OPEN_CUTOFF, "Hz", 0,
                        now.filter() == ChannelFilter.OFF ? OPEN_CUTOFF : now.filterCutoffHz()),
                        value -> effects(channel, e -> e.filtered(
                                value >= OPEN_CUTOFF - 1 ? ChannelFilter.OFF : ChannelFilter.LADDER,
                                (float) value, e.filterResonance())))),
                new Slot("res", () -> knob(StudioPanels.boxKnob("Res", 0, 0.95, "", 2, now.filterResonance()),
                        value -> effects(channel, e -> e.filtered(e.filter(), e.filterCutoffHz(), (float) value)))),
                // the filter swept by an envelope struck at every hit or slice
                new Slot("env", () -> knob(StudioPanels.boxBipolarKnob("Env", -8000, 8000, "Hz", 0,
                        now.filterEnvAmountHz()), value -> effects(channel, e -> e.sweeping((float) value,
                        e.filterAttackSeconds(), e.filterDecaySeconds(), e.filterSustainLevel(),
                        e.filterReleaseSeconds())))));
    }

    private static Slot drive(LiveEffects channel) {
        return new Slot("drive", () -> knob(StudioPanels.boxKnob("Drive", 0, 2, "", 2, channel.params().drive()),
                value -> effects(channel, e -> e.driven(e.shape(), (float) value, e.outputTrim()))));
    }

    /** Delay, reverb and crush, wherever the effects live: a channel's own, or a synth's. */
    private static List<Slot> sends(Supplier<EffectParams> now, Consumer<UnaryOperator<EffectParams>> change) {
        return List.of(
                new Slot("delay", () -> knob(StudioPanels.boxKnob("Delay", 0, 1, "", 2, now.get().delayMix()),
                        value -> change.accept(e -> e.withDelayMix((float) value)))),
                new Slot("verb", () -> knob(StudioPanels.boxKnob("Verb", 0, 1, "", 2, now.get().reverbMix()),
                        value -> change.accept(e -> e.withReverbMix((float) value)))),
                new Slot("crush", () -> knob(StudioPanels.boxKnob("Crush", 0, 1, "", 2, now.get().crush()),
                        value -> change.accept(e -> e.withCrush((float) value)))));
    }

    /** The shape page's bottom row, the same for every part: the echo's time and feedback, the room, the duck. */
    private static List<Slot> details(Supplier<EffectParams> now, Consumer<UnaryOperator<EffectParams>> change) {
        return List.of(
                new Slot("time", () -> knob(StudioPanels.boxExponentialKnob("Time", 20, 2000, "ms", 0,
                        now.get().delayMillis()), value -> change.accept(e -> e.withDelayMillis((float) value)))),
                new Slot("feedback", () -> knob(StudioPanels.boxKnob("Feedback", 0, 0.95, "", 2,
                        now.get().delayFeedback()), value -> change.accept(e -> e.withDelayFeedback((float) value)))),
                new Slot("size", () -> knob(StudioPanels.boxKnob("Size", 0, 1, "", 2, now.get().reverbSize()),
                        value -> change.accept(e -> e.withReverbSize((float) value)))),
                // ducked under the kick, as the studio's sidechain does
                new Slot("duck", () -> knob(StudioPanels.boxKnob("Duck", 0, 1, "", 2, now.get().duckDepth()),
                        value -> change.accept(e -> e.withDuck((float) value, e.duckMillis())))));
    }

    private static PanelKnob knob(PanelKnob knob, DoubleConsumer onTurn) {
        knob.setOnChange(onTurn);
        return knob;
    }

    /** A knob of the selected melody's synth, heard in the notes already sounding. */
    private static void synth(Instrument instrument, UnaryOperator<SynthParams> change) {
        SynthSetting now = instrument.setting();
        if (now != null) {
            instrument.set(new SynthSetting(now.preset(), change.apply(now.params()), now.effects(), now.delaySync()));
        }
    }

    /** A drum row changed by a knob, and heard at once rather than from the next loop. */
    private void playRow(int row, UnaryOperator<GridRow> change) {
        session.changeRow(row, change);
        playback.takeNow();
    }

    /**
     * A knob of a drum row's or a loop's channel: set on the channel the engine is already
     * reading, so it is heard in the hits under way, with nothing to hand over.
     */
    private static void effects(LiveEffects channel, UnaryOperator<EffectParams> change) {
        channel.setParams(change.apply(channel.params()));
    }

    /** A knob of a melody's synth effects. */
    private static void sends(Instrument instrument, UnaryOperator<EffectParams> change) {
        SynthSetting now = instrument.setting();
        if (now != null) {
            instrument.set(new SynthSetting(now.preset(), now.params(), change.apply(now.effects()), now.delaySync()));
        }
    }

    // ---- the box

    /** A kit chosen from disk, with its file assignments shown after it has loaded successfully. */
    private void chooseDrumKit(Node owner) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Load drum samples folder");
        if (drumFolder != null && Files.isDirectory(drumFolder)) chooser.setInitialDirectory(drumFolder.toFile());
        File chosen = chooser.showDialog(owner.getScene().getWindow());
        if (chosen == null) return;
        try {
            SampleBank kit = playback.loadDrumKit(chosen.toPath());
            chosenDrumKit = kit;
            drumFolder = chosen.toPath();
            session.setDrumSamplesFolder(drumFolder);
            StringBuilder summary = new StringBuilder();
            for (Drum drum : Drum.values()) {
                Path source = kit.sourceFiles().get(drum);
                summary.append(drum.name().toLowerCase(Locale.ROOT).replace('_', ' ')).append(": ")
                        .append(source == null ? "synthesized" : source.getFileName()).append('\n');
            }
            Alert report = new Alert(Alert.AlertType.INFORMATION);
            report.initOwner(owner.getScene().getWindow());
            report.setTitle("Drum samples loaded");
            report.setHeaderText(chosen.getName());
            report.setContentText(summary.toString());
            report.showAndWait();
        } catch (Exception failure) {
            showError(failure);
        }
    }

    /** The same file actions as the track strip, with a fresh workspace and the optional demo. */
    private MenuBar menuBar() {
        MenuBar bar = new MenuBar();
        bar.setStyle("-fx-background-color: transparent;");
        Menu file = new Menu("_File");
        MenuItem fresh = new MenuItem("New session");
        fresh.setAccelerator(KeyCombination.keyCombination("Shortcut+N"));
        fresh.setOnAction(event -> replaceJam(session::startEmpty));
        MenuItem open = new MenuItem("Open session...");
        open.setAccelerator(KeyCombination.keyCombination("Shortcut+O"));
        open.setOnAction(event -> chooseProject(bar));
        MenuItem save = new MenuItem("Save session");
        save.setAccelerator(KeyCombination.keyCombination("Shortcut+S"));
        save.setOnAction(event -> saveProject(bar, false));
        MenuItem saveAs = new MenuItem("Save session as...");
        saveAs.setAccelerator(KeyCombination.keyCombination("Shortcut+Shift+S"));
        saveAs.setOnAction(event -> saveProject(bar, true));
        MenuItem midi = new MenuItem("Import MIDI...");
        midi.setAccelerator(KeyCombination.keyCombination("Shortcut+I"));
        midi.setOnAction(event -> chooseMidi(bar));
        MenuItem audio = new MenuItem("Import audio loop...");
        audio.setAccelerator(KeyCombination.keyCombination("Shortcut+Shift+I"));
        audio.setOnAction(event -> chooseLoop(bar));
        MenuItem drums = new MenuItem("Load drum samples folder...");
        drums.setOnAction(event -> chooseDrumKit(bar));
        Menu demo = new Menu("Load demo");
        MenuItem disco = new MenuItem("Disco in A minor");
        disco.setOnAction(event -> replaceJam(() -> DemoJam.startIn(session)));
        MenuItem hipHop = new MenuItem("Hip-hop in C minor");
        hipHop.setOnAction(event -> replaceJam(() -> HipHopJam.startIn(session)));
        MenuItem dancehall = new MenuItem("Dancehall in G minor");
        dancehall.setOnAction(event -> replaceJam(() -> DancehallJam.startIn(session)));
        MenuItem funk = new MenuItem("Da Funk in G minor");
        funk.setOnAction(event -> {
            Path folder = Path.of("samples", "da-funk").toAbsolutePath();
            try {
                SampleBank kit = Files.isDirectory(folder) ? SampleBank.loadKit(folder, AudioEngine.DEFAULT_SAMPLE_RATE) : null;
                replaceJam(() -> DaFunkJam.startIn(session), kit, folder);
            } catch (Exception failure) {
                showError(failure);
            }
        });
        demo.getItems().addAll(disco, hipHop, dancehall, funk);
        MenuItem exit = new MenuItem("Exit");
        exit.setOnAction(event -> Platform.exit());
        file.getItems().addAll(fresh, open, save, saveAs, new SeparatorMenuItem(), midi, audio, drums,
                new SeparatorMenuItem(), demo, new SeparatorMenuItem(), exit);
        Menu transport = new Menu("_Playback");
        MenuItem toggle = new MenuItem("Play / Stop");
        toggle.setOnAction(event -> togglePlayback());
        MenuItem showcase = new MenuItem(tour == null ? "Start Showcase" : "Back to session");
        showcase.setOnAction(event -> switchBox.run());
        ToggleGroup bufferSizes = new ToggleGroup();
        for (AudioEngine.OutputBuffer buffer : AudioEngine.OutputBuffer.values()) {
            RadioMenuItem size = new RadioMenuItem(buffer.blocks() + " blocks");
            size.setToggleGroup(bufferSizes);
            size.setSelected(buffer == playback.outputBuffer());
            size.setOnAction(event -> playback.setOutputBuffer(buffer));
            audioBuffer.getItems().add(size);
        }
        transport.getItems().addAll(toggle, showcase, new SeparatorMenuItem(), audioBuffer);
        Menu edit = new Menu("_Edit");
        MenuItem undo = new MenuItem("Undo");
        undo.setAccelerator(KeyCombination.keyCombination("Shortcut+Z"));
        undo.setOnAction(event -> {
            if (!playback.playing() && session.undo()) refreshJamView();
        });
        MenuItem redo = new MenuItem("Redo");
        redo.setAccelerator(KeyCombination.keyCombination("Shortcut+Shift+Z"));
        redo.setOnAction(event -> {
            if (!playback.playing() && session.redo()) refreshJamView();
        });
        edit.getItems().addAll(undo, redo);
        bar.getMenus().addAll(file, edit, transport);
        return bar;
    }

    /** A different jam starts stopped, with the first drum row visible and its tempo on the strip. */
    private void replaceJam(Runnable load) {
        replaceJam(load, null, null);
    }

    private void replaceJam(Runnable load, SampleBank demoKit, Path demoFolder) {
        releaseEffects();
        playback.stop();
        load.run();
        session.setDrumSamplesFolder(demoKit == null ? drumFolder : demoFolder);
        playback.useDrumKit(demoKit == null ? chosenDrumKit : demoKit);
        projectFile = null;
        ((Stage)trackScroll.getScene().getWindow()).setTitle("Groovebox");
        refreshJamView();
    }

    private void refreshJamView() {
        drumRow = 0;
        viewPage = 0;
        chosenSlice = -1;
        tempo.show(session.bpm());
        showTransport();
        int track = session.tracks().selectedIndex();
        select(switch (session.tracks().selected()) {
            case StudioTrack.Drums drums -> new Part.DrumRow(0);
            case StudioTrack.Melody melody -> new Part.Melody(track);
            case StudioTrack.Loop loop -> new Part.Loop(track);
        });
        trackScroll.setHvalue(0);
    }

    private FileChooser projectChooser(boolean saving) {
        FileChooser chooser = new FileChooser();
        if (saving) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("YAML sessions", "*.yml", "*.yaml"));
        } else {
            chooser.getExtensionFilters().addAll(
                    new FileChooser.ExtensionFilter("Groovebox sessions", "*.yml", "*.yaml", "*.properties"),
                    new FileChooser.ExtensionFilter("YAML sessions", "*.yml", "*.yaml"),
                    new FileChooser.ExtensionFilter("Legacy properties", "*.properties"));
        }
        if (projectFile != null && Files.isDirectory(projectFile.getParent())) {
            chooser.setInitialDirectory(projectFile.getParent().toFile());
            String name = projectFile.getFileName().toString();
            if (saving && !yamlProject(projectFile)) {
                int dot = name.lastIndexOf('.');
                name = (dot < 0 ? name : name.substring(0, dot)) + ".yml";
            }
            chooser.setInitialFileName(name);
        } else chooser.setInitialFileName("jam.yml");
        return chooser;
    }

    private static boolean yamlProject(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".yml") || name.endsWith(".yaml");
    }

    private void chooseProject(Node owner) {
        FileChooser chooser = projectChooser(false);
        chooser.setTitle("Open session");
        File chosen = chooser.showOpenDialog(owner.getScene().getWindow());
        if (chosen != null) {
            try { openProject(chosen.toPath()); }
            catch (Exception failure) { showError(failure); }
        }
    }

    /** A failed read leaves the workspace playing; a successfully opened project starts stopped. */
    private void openProject(Path file) throws Exception {
        SampleBank kit = session.open(file);
        releaseEffects();
        playback.stop();
        drumFolder = session.drumSamplesFolder();
        chosenDrumKit = kit == null ? defaultDrumKit : kit;
        playback.useDrumKit(chosenDrumKit);
        projectFile = file.toAbsolutePath().normalize();
        ((Stage)trackScroll.getScene().getWindow()).setTitle("Groovebox · " + projectFile.getFileName());
        refreshJamView();
    }

    private void saveProject(Node owner, boolean chooseFile) {
        Path target = projectFile;
        if (chooseFile || target == null || !yamlProject(target)) {
            FileChooser chooser = projectChooser(true);
            chooser.setTitle("Save session");
            File chosen = chooser.showSaveDialog(owner.getScene().getWindow());
            if (chosen == null) return;
            target = chosen.toPath();
            if (!yamlProject(target)) {
                target = target.resolveSibling(target.getFileName() + ".yml");
            }
        }
        try {
            session.save(target);
            projectFile = target.toAbsolutePath().normalize();
            ((Stage)owner.getScene().getWindow()).setTitle("Groovebox · " + projectFile.getFileName());
        } catch (Exception failure) { showError(failure); }
    }

    /**
     * The active view sits above a shared transport and the audio status line, so play and tempo
     * stay in place when the view changes.
     */
    private StackPane layout() {
        Label name = new Label("groovebox");
        name.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: " + Look.web(Look.INK) + ";");
        shift.setFocusTraversable(false);
        shift.setOnAction(event -> toggleShift());
        Tooltip.install(shift, new Tooltip("The knobs' other page, printed in orange under them (Tab)"));
        showShift();
        Region beforeShift = new Region();
        HBox.setHgrow(beforeShift, Priority.ALWAYS);
        ToggleGroup views = new ToggleGroup();
        HBox title = new HBox(10, name, menuBar());
        for (View tabView : View.values()) {
            String id = tabView.name().toLowerCase(Locale.ROOT);
            var tab = new ToggleButton(Character.toUpperCase(id.charAt(0)) + id.substring(1));
            tab.setId("view-" + id);
            tab.setToggleGroup(views);
            tab.setOnAction(event -> showView(tabView));
            tabs.put(tabView, tab);
            title.getChildren().add(tab);
        }
        showcaseButton.setId("showcase");
        showcaseButton.setText(tour == null ? "Showcase" : "← Back");
        if (tour == null) showcaseButton.setGraphic(Glyph.play(10, Color.web(Look.PLAY)));
        showcaseButton.setFocusTraversable(false);
        showcaseButton.setTooltip(new Tooltip(tour == null
                ? "Play a 44-second live demo with sound. Your session stays here."
                : "Return to your session and discard the demo"));
        showcaseButton.setStyle("-fx-background-color: #fae2d4; -fx-text-fill: #913818; -fx-font-size: 12px;"
                + "-fx-font-weight: bold; -fx-background-radius: 14; -fx-padding: 4 11; -fx-cursor: hand;");
        showcaseButton.setOnAction(event -> switchBox.run());
        title.getChildren().addAll(beforeShift, shift, showcaseButton);
        title.setAlignment(Pos.CENTER_LEFT);

        knobs.setId("knobs");
        chips.setId("track-chips");
        knobs.setHgap(8);
        knobs.setVgap(10);
        knobs.setPrefWidth(KNOBS_WIDTH);
        knobs.setAlignment(Pos.TOP_CENTER);
        Node display = screen.canvas();
        display.setOnMouseMoved(event -> display.setCursor(selected instanceof Part.Loop
                || selected instanceof Part.DrumRow && Screen.drumRowAt(event.getY(), session.rows().size()) >= 0
                || selected instanceof Part.Melody && screen.noteAt(event.getX(), event.getY()) != null
                ? Cursor.HAND : Cursor.DEFAULT));
        display.setOnContextMenuRequested(event -> {
            if (selected instanceof Part.DrumRow) {
                int row = Screen.drumRowAt(event.getY(), session.rows().size());
                if (row >= 0) {
                    showDrumRowMenu(display, row, event.getScreenX(), event.getScreenY());
                    event.consume();
                }
            } else if (selected instanceof Part.Melody && !playback.playing() && !shown.isEmpty()) {
                Note note = screen.noteAt(event.getX(), event.getY());
                if (note != null) {
                    showNoteMenu(display, note, event.getScreenX(), event.getScreenY());
                    event.consume();
                }
            }
        });
        display.setOnDragDetected(event -> {
            int slice = sliceOnScreen(event.getX());
            if (slice >= 0) {
                // carried to a pad, which plays it from then on
                Pads.startDrag(display, slice);
            }
            event.consume();
        });
        display.setOnMouseClicked(event -> {
            int slice = event.isStillSincePress() ? sliceOnScreen(event.getX()) : -1;
            if (slice >= 0) {
                // picked for the pads to play when pressed, until it is clicked again
                chosenSlice = chosenSlice == slice ? -1 : slice;
                shown = "";
            }
        });
        display.setOnMousePressed(event -> {
            if (selected instanceof Part.Loop(int track)) {
                // heard as soon as it is touched, whether it is then picked or carried
                int slice = sliceOnScreen(event.getX());
                if (slice >= 0) {
                    trySlice(loopAt(track), slice);
                }
                return;
            }
            int row = selected instanceof Part.DrumRow ? Screen.drumRowAt(event.getY(), session.rows().size()) : -1;
            if (row >= 0) {
                select(new Part.DrumRow(row));
            }
        });
        pageTabs.setAlignment(Pos.CENTER);
        VBox knobColumn = new VBox(8, pageTabs, knobs);
        knobColumn.setPrefWidth(KNOBS_WIDTH);
        knobColumn.setMinHeight(KNOBS_HEIGHT);
        HBox top = new HBox(GAP, screen.node(), knobColumn);

        play.setPrefSize(PLAY_WIDTH, Strip.HEIGHT);
        play.setMinSize(PLAY_WIDTH, Strip.HEIGHT);
        play.setFocusTraversable(false);
        Tooltip.install(play, new Tooltip("Play and stop (Space)"));
        play.setOnAction(event -> togglePlayback());
        showTransport();
        tempo.show(session.bpm());
        VBox instrumentView = new VBox(16, top, pads.node(), trackBar());
        instrumentView.setId("instrument-view");
        mixer = new MixerView(session, track -> select(switch (session.tracks().get(track)) {
            case StudioTrack.Drums ignored -> new Part.DrumRow(drumRow);
            case StudioTrack.Melody ignored -> new Part.Melody(track);
            case StudioTrack.Loop ignored -> new Part.Loop(track);
        }), () -> showView(View.INSTRUMENT), track -> chooseMidiWindow(mixer.node(), track), this::mixChanged);
        panels.put(View.INSTRUMENT, instrumentView);
        panels.put(View.MIXER, mixer.node());
        panels.put(View.EFFECTS, performance());
        panels.put(View.SCOPE, scope.node());
        engineView = new EngineView(INSIDE, VIEW_HEIGHT, session, fxPad, this::mixChanged,
                () -> showView(View.SCOPE));
        panels.put(View.ENGINE, engineView.node());
        for (SynthPage page : SynthPage.values()) {
            // lower case, as shift is: they are the same kind of thing, another set of knobs
            ToggleButton button = new ToggleButton(page.name().toLowerCase(Locale.ROOT));
            button.setId("synth-page-" + page.name().toLowerCase(Locale.ROOT));
            button.setOnAction(event -> {
                synthPage = page;
                showKnobs();
            });
            synthPages.put(page, button);
        }
        pageTabs.getChildren().setAll(synthPages.values());
        nova.setId("synth-a");
        wah.setId("synth-b");
        nova.setOnAction(event -> audition(false));
        wah.setOnAction(event -> audition(true));
        wah.setTooltip(new Tooltip("Fixed reference. Synth knobs edit A. Both share the track effects."));
        synthControls.getChildren().setAll(nova, wah);
        synthControls.setAlignment(Pos.CENTER_LEFT);
        HBox transport = new HBox(16, play, tempo.node(), synthControls, mixer.inspector(), engineView.controls());
        if (tour != null) transport.getChildren().add(tour);
        transport.setId("transport"); play.setId("play-stop");
        transport.setAlignment(Pos.CENTER_LEFT);

        StackPane viewsPane = new StackPane();
        viewsPane.getChildren().addAll(panels.values());
        showView(View.INSTRUMENT);
        viewsPane.setAlignment(Pos.TOP_LEFT);
        // The views share a fixed space so switching screens keeps the box the same size.
        viewsPane.setMinHeight(VIEW_HEIGHT); viewsPane.setPrefHeight(VIEW_HEIGHT); viewsPane.setMaxHeight(VIEW_HEIGHT);

        status.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px; -fx-text-fill: "
                + Look.web(Look.QUIET_INK) + ";");
        Label made = new Label("jdk " + Runtime.version().feature() + " · javafx · java sound");
        made.setStyle(status.getStyle());
        audioDiagnostics.setId("audio-diagnostics");
        audioDiagnostics.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px; -fx-text-fill: "
                + Look.web(Look.INK) + ";");
        audioDiagnostics.setTooltip(new Tooltip("Buffer is the capacity reported by Java Sound.\n"
                + "Queued estimates how much audio is waiting in that buffer.\n"
                + "Render measures the time to mix, limit and encode the latest block."));
        audioDiagnostics.setAlignment(Pos.CENTER);
        audioDiagnostics.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(audioDiagnostics, Priority.ALWAYS);
        HBox footer = new HBox(12, made, audioDiagnostics, status);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox body = new VBox(16, title, viewsPane, transport, footer);
        VBox.setMargin(footer, new Insets(2, 0, 0, 0));
        body.setPadding(new Insets(20, 24, 16, 24));
        body.setPrefWidth(INSIDE + 48);
        body.setMaxWidth(INSIDE + 48);
        body.setStyle("-fx-background-color: " + Look.web(Look.BODY_EDGE) + ", " + Look.web(Look.BODY)
                + "; -fx-background-insets: 0, 1; -fx-background-radius: 22, 21;");
        StackPane room = new StackPane(body);
        room.setPadding(new Insets(20));
        room.setStyle("-fx-background-color: " + Look.web(Look.ROOM) + ";");
        return room;
    }

    private void mixChanged() {
        showChips();
        shown = "";
    }

    private void showView(View next) {
        view = next;
        boolean instrument = next == View.INSTRUMENT;
        boolean mixing = next == View.MIXER;
        boolean inspect = mixing && !touring();
        mixer.inspector().setVisible(inspect); mixer.inspector().setManaged(inspect);
        boolean experiment = next == View.ENGINE && !touring();
        engineView.controls().setVisible(experiment);
        engineView.controls().setManaged(experiment);
        panels.forEach((key, panel) -> {
            panel.setVisible(key == next);
            panel.setManaged(key == next);
            ToggleButton tab = tabs.get(key);
            tab.setSelected(key == next);
            styleViewTab(tab);
        });
        showSynthControls();
        showShiftButton();
        scope.observe(next == View.SCOPE ? playback.live() : null);
        engineView.observe(next == View.ENGINE ? playback.live() : null);
        if (mixing) mixer.refresh(playback.live() == null ? MixLevels.SILENT : playback.live().levels());
    }

    private static void styleViewTab(ToggleButton tab) {
        tab.setFocusTraversable(false);
        tab.setStyle("-fx-background-color: " + (tab.isSelected() ? Look.CHIP_ON : Look.CHIP_OFF)
                + "; -fx-text-fill: " + (tab.isSelected() ? Look.CHIP_ON_TEXT : Look.CHIP_OFF_TEXT)
                + "; -fx-background-radius: 14; -fx-padding: 3 14; -fx-font-size: 13px; -fx-cursor: hand;");
    }

    /** The effects played over the whole mix, with explicit locks and one release for all cards. */
    private Node performance() {
        double rightWidth = 432;
        double leftWidth = INSIDE - 24 - 16 - rightWidth;
        double[] slices = {0.25, 0.5, 1.0, 2.0};
        Strip beatRepeat = Strip.zones("Beat Repeat", List.of("1/16", "1/8", "1/4", "1/2"), rightWidth, zone -> {
            var live = playback.live();
            if (live != null) {
                live.beatRepeat(zone < 0 ? 0 : slices[(int) zone]);
            }
        });
        strips.add(beatRepeat);
        List<Integer> stutterMillis = List.of(20, 40, 80, 120);
        List<String> millisLabels = stutterMillis.stream().map(millis -> millis + " ms").toList();
        List<String> syncLabels = List.of("1/16T", "1/8T", "1/8", "1/4");
        double[] stutterBeats = {1.0 / 6, 1.0 / 3, 0.5, 1};
        ToggleButton stutterSync = new ToggleButton("Sync");
        stutterSync.setId("fx-stutter-sync");
        stutterSync.setAccessibleText("Stutter Sync");
        stutterSync.setStyle("-fx-font-size: 10px; -fx-padding: 2 6;");
        stutterSync.setTooltip(new Tooltip("Use beat lengths for Stutter. T marks a triplet."));
        stutter = Strip.zones("Stutter", millisLabels, rightWidth, zone -> {
            var live = playback.live();
            if (live != null) {
                if (zone < 0) live.stutter(0);
                else if (stutterSync.isSelected()) live.stutterBeats(stutterBeats[(int) zone]);
                else live.stutter(stutterMillis.get((int) zone));
            }
        });
        stutterSync.setOnAction(event -> stutter.setZoneLabels(stutterSync.isSelected() ? syncLabels : millisLabels));
        stutter.addHeaderControl(stutterSync);
        strips.add(stutter);
        fxPad = new FxPad((filter, dub) -> {
            var live = playback.live();
            if (live != null) {
                live.performance().filter(filter);
                live.performance().dub(dub);
            }
        });
        Strip talkbox = Strip.continuous("Talkbox", leftWidth, value -> {
            var live = playback.live();
            if (live != null) {
                live.performance().talkbox(value);
            }
        });
        strips.add(talkbox);

        fxPad.setMinHeight(203); fxPad.setPrefHeight(203); fxPad.setMaxHeight(203);
        VBox left = new VBox(10, fxPad, talkbox.node());
        left.setPrefWidth(leftWidth);
        VBox right = new VBox(8, scatterControls(rightWidth), beatRepeat.node(), stutter.node());
        right.setPrefWidth(rightWidth);
        HBox.setHgrow(right, Priority.ALWAYS); HBox.setHgrow(left, Priority.ALWAYS);
        HBox row = new HBox(16, left, right);
        Label title = new Label("Master FX");
        title.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: " + Look.web(Look.INK) + ";");
        Region gap = new Region(); HBox.setHgrow(gap, Priority.ALWAYS);
        Button release = new Button("Release FX"); release.setId("release-fx");
        release.setStyle("-fx-font-size: 11px; -fx-padding: 4 9;");
        release.setOnAction(event -> releaseEffects());
        HBox header = new HBox(8, title, gap, release); header.setAlignment(Pos.CENTER_LEFT);
        VBox panel = new VBox(10, header, row); panel.setPadding(new Insets(12));
        panel.setId("global-effects");
        panel.setMinHeight(VIEW_HEIGHT); panel.setPrefHeight(VIEW_HEIGHT); panel.setMaxHeight(VIEW_HEIGHT);
        panel.setStyle("-fx-background-color: #e4e1d7; -fx-border-color: #c5c2b5; -fx-border-radius: 11; -fx-background-radius: 11;");
        panel.getStylesheets().add(Groovebox.class.getResource("master-fx.css").toExternalForm());
        return panel;
    }

    private Node scatterControls(double width) {
        scatter = Strip.zones("Scatter", List.of("25%", "50%", "75%", "100%"), width, zone -> {
            var live = playback.live();
            if (live != null) live.scatter((zone + 1) * 0.25);
        });
        strips.add(scatter);
        Tooltip.install(scatter.node(), new Tooltip("Chance of a repeat on each step. Hold a pad or use Lock."));

        var steps = ScatterTiming.Step.values();
        var ranges = ScatterTiming.Range.values();
        var step = StudioPanels.boxStepKnob("Step", Arrays.stream(steps).map(ScatterTiming.Step::label).toList(),
                scatterTiming.step().ordinal());
        var range = StudioPanels.boxStepKnob("Repeat range", Arrays.stream(ranges).map(ScatterTiming.Range::label).toList(),
                scatterTiming.range().ordinal());
        step.node().setId("fx-scatter-step");
        step.node().setAccessibleText("Scatter step length");
        range.node().setId("fx-scatter-range");
        range.node().setAccessibleText("Scatter repeat range");
        DoubleConsumer update = ignored -> {
            var selectedStep = steps[(int) step.value()];
            var selectedRange = ranges[(int) range.value()];
            if (scatterTiming.step() == selectedStep && scatterTiming.range() == selectedRange) return;
            scatterTiming = new ScatterTiming(selectedStep, selectedRange);
            var live = playback.live();
            if (live != null) live.scatterTiming(scatterTiming);
        };
        step.setOnChange(update);
        range.setOnChange(update);
        VBox card = new VBox(4, scatter.compact(), StudioPanels.knobRow(step.node(), range.node()));
        card.setPadding(new Insets(7, 10, 8, 10));
        card.getStyleClass().add("fx-scatter-card");
        return card;
    }

    private void releaseEffects() {
        strips.forEach(Strip::release);
        if (fxPad != null) fxPad.release();
        var live = playback.live();
        if (live != null) live.cancelStutter();
    }

    static void showError(Throwable failure) {
        Alert alert = new Alert(Alert.AlertType.ERROR, String.valueOf(failure.getMessage()));
        alert.setHeaderText(failure.getClass().getSimpleName());
        alert.show();
    }
}
