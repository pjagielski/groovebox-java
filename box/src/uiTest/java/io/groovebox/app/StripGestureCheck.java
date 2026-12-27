package io.groovebox.app;

import io.groovebox.audio.PerformanceFx;
import io.groovebox.audio.SampleBank;
import io.groovebox.session.DaFunkJam;
import io.groovebox.session.DemoJam;
import io.groovebox.session.Session;
import io.groovebox.ui.EngineView;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.MouseButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Runs real slider-skin gestures without audio; separate from the offline test suite because it needs a display. */
public final class StripGestureCheck extends Application {
    private final List<Throwable> failures = new ArrayList<>();

    @Override public void start(Stage stage) {
        Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> failures.add(error));
        var values = new ArrayList<Double>();
        List<Strip> effects = List.of(Strip.continuous("Filter", 200, values::add),
                Strip.continuous("Dub", 200, values::add), Strip.continuous("Talkbox", 200, values::add));
        VBox root = new VBox(); effects.forEach(effect -> root.getChildren().add(effect.node()));
        Strip compactTalkbox = Strip.continuous("Talkbox", 400, values::add);
        List<Double> beatRepeats = new ArrayList<>();
        List<Double> stutters = new ArrayList<>();
        Strip beatRepeat = Strip.zones("Beat Repeat", List.of("1/16", "1/8", "1/4", "1/2"), 400, beatRepeats::add);
        Strip stutter = Strip.zones("Stutter", List.of("20 ms", "40 ms", "80 ms", "120 ms"),
                400, stutters::add);
        double[] xy = {-1, -1};
        FxPad pad = new FxPad((filter, dub) -> { xy[0] = filter; xy[1] = dub; });
        root.getChildren().addAll(compactTalkbox.compact(), beatRepeat.compact(), stutter.compact(), pad);
        stage.setScene(new Scene(root, 480, 395)); stage.show();
        Platform.runLater(() -> {
            try {
                root.applyCss(); root.layout();
                var sliders = new ArrayList<>(effects); sliders.add(compactTalkbox);
                for (Strip effect : sliders) {
                    Slider slider = (Slider) effect.node().lookup(".slider");
                    ToggleButton lock = (ToggleButton) effect.node().lookup(".toggle-button");
                    double neutral = slider.getValue();
                    Node thumb = slider.lookup(".thumb");
                    gesture(thumb, MouseButton.SECONDARY);
                    if (!lock.isSelected() || slider.getValue() != neutral) throw new AssertionError("Right drag moved slider or failed to lock");
                    gesture(slider.lookup(".track"), MouseButton.SECONDARY);
                    if (lock.isSelected() || slider.getValue() != neutral) throw new AssertionError("Right track drag failed to unlock");
                    mouse(thumb, MouseEvent.MOUSE_PRESSED, MouseButton.PRIMARY, 5, true);
                    mouse(thumb, MouseEvent.MOUSE_DRAGGED, MouseButton.PRIMARY, 25, true);
                    double dragged = slider.getValue();
                    if (dragged <= neutral || values.getLast() != dragged) throw new AssertionError("Primary drag stopped publishing");
                    mouse(thumb, MouseEvent.MOUSE_RELEASED, MouseButton.PRIMARY, 25, false);
                    if (slider.getValue() != neutral || values.getLast() != -1) throw new AssertionError("Release failed to reset unlocked effect");
                    lock.fire();
                    gesture(thumb, MouseButton.PRIMARY);
                    if (slider.getValue() <= neutral || values.getLast() != slider.getValue()) throw new AssertionError("Locked effect was released");
                    effect.release();
                    if (lock.isSelected() || slider.getValue() != neutral || values.getLast() != -1) throw new AssertionError("Force release failed");
                }
                checkPad(pad, xy);
                checkRepeatButtons(beatRepeat, stutter, beatRepeats, stutters);
                checkEngine(stage, pad);
                checkScopeShortcut(stage);
                checkFunk(stage);
                if (!failures.isEmpty()) throw new AssertionError("Slider drag failed", failures.getFirst());
                System.out.println("PASS: slider gestures, XY pad, both repeats, engine controls, PCM 16 to Scope and synth A/B");
                Platform.exit();
            } catch (Throwable error) { error.printStackTrace(); System.exit(1); }
        });
    }

    private static void checkFunk(Stage stage) throws Exception {
        var session = new Session();
        DaFunkJam.startIn(session);
        var box = new Box(SampleBank.from(Map.of()), null, null, () -> {});
        var file = Files.createTempFile("funk-test", ".yml");
        try {
            session.save(file);
            box.open(file);
            box.show(stage);
            var root = stage.getScene().getRoot();
            var a = (ToggleButton) root.lookup("#synth-a");
            var b = (ToggleButton) root.lookup("#synth-b");
            var filter = (ToggleButton) root.lookup("#synth-page-filter");
            var env = (ToggleButton) root.lookup("#synth-page-env");
            var pages = Map.of(
                    "osc", upper("Wave", "Voices", "Detune", "Sub", "Motion", "Osc 2", "Level", "Vibrato", "Rate", "Glide"),
                    "filter", upper("Cutoff", "Res", "Env", "Accent", "Type", "Key", "Gate", "Drive", "Shape", "Pos"),
                    "env", upper("Attack", "Decay", "Sustain", "Release", "End", "F.atk", "F.dec", "F.sus", "F.rel", "Curve"),
                    "fx", upper("Delay", "Verb", "Crush", "Duck", "Tone", "Time", "Feedback", "Size", "Damp", "Mode"));
            var shift = root.lookupAll(".button").stream()
                    .filter(node -> node instanceof Button button && "shift".equals(button.getText()))
                    .findFirst().orElseThrow();
            if (!a.isSelected() || b.isSelected() || !a.getParent().isVisible()) throw new AssertionError("Missing A/B");
            if (!filter.isSelected()) throw new AssertionError("Not on the filter page");
            for (var page : List.of("osc", "filter", "env", "fx")) {
                ((ToggleButton) root.lookup("#synth-page-" + page)).fire();
                if (!knobNames(root).equals(pages.get(page)))
                    throw new AssertionError(page + " page holds " + knobNames(root));
                if (shift.isVisible()) throw new AssertionError("Shift shown on " + page + " with nothing under it");
            }
            env.fire();
            env.fire();
            if (!env.isSelected()) throw new AssertionError("A second click let go of the page");
            b.fire();
            if (a.isSelected() || !b.isSelected() || !env.isSelected() || filter.isSelected())
                throw new AssertionError("Lost B or the page");
            ((ToggleButton) root.lookup("#view-engine")).fire();
            if (a.getParent().isManaged()) throw new AssertionError("Synth controls in Engine");
            ((ToggleButton) root.lookup("#view-instrument")).fire();
            a.fire();
            if (!a.isSelected() || b.isSelected() || !env.isSelected()) throw new AssertionError("Lost A or the page");
        } finally {
            box.close();
            Files.deleteIfExists(file);
        }
    }

    /** The names over the eight knobs, as the box writes them. */
    private static List<String> knobNames(javafx.scene.Parent root) {
        var names = new ArrayList<String>();
        for (Node cell : ((javafx.scene.Parent) root.lookup("#knobs")).getChildrenUnmodifiable()) {
            Node dial = ((VBox) cell).getChildren().getFirst();
            if (dial.isVisible()) names.add(((javafx.scene.control.Label) dial.lookup(".label")).getText());
        }
        return names;
    }

    private static List<String> upper(String... names) {
        return java.util.Arrays.stream(names).map(String::toUpperCase).toList();
    }

    private static void checkScopeShortcut(Stage stage) throws Exception {
        var box = new Box(SampleBank.from(Map.of()), null, null, () -> {});
        try {
            box.open(null);
            box.show(stage);
            var root = stage.getScene().getRoot();
            var engine = (ToggleButton) root.lookup("#view-engine");
            var scope = (ToggleButton) root.lookup("#view-scope");
            engine.fire();
            root.applyCss();
            root.layout();
            var pcm = (Button) root.lookup("#engine-pcm");
            if (pcm == null || !pcm.isVisible()) throw new AssertionError("Missing PCM 16 shortcut");
            var code = (ToggleButton) root.lookup("#engine-java");
            code.fire();
            if (pcm.isVisible()) throw new AssertionError("PCM 16 covers the Java code");
            code.fire();
            gesture(pcm, MouseButton.PRIMARY);
            if (!scope.isSelected() || engine.isSelected() || !root.lookup("#master-scope").isVisible()) {
                throw new AssertionError("PCM 16 did not open Scope");
            }
            if (!root.lookup("#scope-freeze").isDisabled()) throw new AssertionError("Freeze needs a signal");
            var span = (ToggleButton) root.lookup("#scope-5ms");
            span.fire();
            engine.fire();
            pcm.fire();
            if (!span.isSelected()) throw new AssertionError("PCM 16 reset the timebase");
        } finally {
            box.close();
        }
    }

    private static void checkEngine(Stage stage, FxPad pad) {
        var session = new Session();
        DemoJam.startIn(session);
        session.tracks().add(session.duplicate(session.tracks().get(1)));
        session.publish();
        var engine = new EngineView(830, 354, session, pad.masterFilter(), () -> {}, () -> {});
        var root = new VBox(engine.node(), engine.controls());
        stage.setScene(new Scene(root, 830, 410));
        engine.refresh(System.nanoTime(), -1, null);
        root.applyCss();
        root.layout();
        var mute = (ToggleButton) root.lookup("#engine-mute-0");
        var image = engine.node().snapshot(null, null).getPixelReader();
        for (int x : new int[]{5, 85, 360, 373, 520, 670, 824}) {
            if (image.getColor(x, 101).getBrightness() > .45) {
                throw new AssertionError("Light gap in Engine signal path at " + x);
            }
        }
        if (image.getColor(5, 25).getBrightness() < .8 || image.getColor(5, 300).getBrightness() < .8) {
            throw new AssertionError("Engine header and diagnostics should stay light");
        }
        ((Button) root.lookup("#engine-next")).fire();
        engine.refresh(System.nanoTime(), -1, null);
        mute.fire();
        if (!session.tracks().get(4).muted() || session.tracks().get(0).muted()) {
            throw new AssertionError("Engine muted the wrong page");
        }
        ((ToggleButton) root.lookup("#engine-java")).fire();
        engine.refresh(System.nanoTime(), -1, null);
        if (mute.isVisible()) throw new AssertionError("Mute button on top of code");
        var stall = (Button) root.lookup("#engine-stall");
        if (!stall.isDisabled()) throw new AssertionError("Stall must only run on a simulated queue");
        ((ToggleButton) root.lookup("#engine-blocks-2")).fire();
        if (stall.isDisabled()) throw new AssertionError("Cannot start buffer simulation while stopped");
        stall.fire();
        engine.refresh(System.nanoTime(), -1, null);
        ((ToggleButton) root.lookup("#engine-live")).fire();
        if (!stall.isDisabled()) throw new AssertionError("Live queue still in simulation mode");
    }

    private static void checkRepeatButtons(Strip beatRepeat, Strip stutter, List<Double> beatRepeats,
                                           List<Double> stutters) {
        Node beat = beatRepeat.node().lookup("#fx-beat-repeat-zone-1");
        mouse(beat, MouseEvent.MOUSE_PRESSED, MouseButton.PRIMARY, 5, true);
        ToggleButton lock = (ToggleButton) beatRepeat.node().lookup("#fx-lock-beat-repeat");
        lock.fire();
        mouse(beat, MouseEvent.MOUSE_RELEASED, MouseButton.PRIMARY, 5, false);
        if (beatRepeats.getLast() != 1) throw new AssertionError("Beat Repeat did not stay locked");

        for (int i = 0; i < 4; i++) {
            Node zone = stutter.node().lookup("#fx-stutter-zone-" + i);
            mouse(zone, MouseEvent.MOUSE_PRESSED, MouseButton.PRIMARY, 5, true);
            if (stutters.getLast() != i) throw new AssertionError("Stutter did not start on press");
            mouse(zone, MouseEvent.MOUSE_RELEASED, MouseButton.PRIMARY, 5, false);
            if (stutters.getLast() != -1) throw new AssertionError("Stutter did not request release");
        }
        Node first = stutter.node().lookup("#fx-stutter-zone-0");
        var stutterLock = (ToggleButton) stutter.node().lookup("#fx-lock-stutter");
        gesture(first, MouseButton.SECONDARY);
        gesture(first, MouseButton.PRIMARY);
        if (!stutterLock.isSelected() || stutters.getLast() != 0) {
            throw new AssertionError("Stutter did not stay locked after releasing the button");
        }
        stutterLock.fire();
        if (stutters.getLast() != -1) throw new AssertionError("Unlock did not request release");
        key(first, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        if (stutters.getLast() != 0) throw new AssertionError("Enter did not start Stutter");
        key(first, KeyEvent.KEY_RELEASED, KeyCode.ENTER);
        if (stutters.getLast() != -1) throw new AssertionError("Enter release did not release Stutter");
        stutterLock.fire();
        stutter.setZoneLabels(List.of("1/16T", "1/8T", "1/8", "1/4"));
        if (stutterLock.isSelected() || stutters.getLast() != -1 || !((Button) first).getText().equals("1/16T")) {
            throw new AssertionError("Changing choices did not update Stutter pads and release the old lock");
        }
        beatRepeat.release();
        if (lock.isSelected() || beatRepeats.getLast() != -1) throw new AssertionError("Beat Repeat did not reset");
    }

    private static void checkPad(FxPad pad, double[] xy) {
        Node surface = pad.lookup("#fx-xy-surface");
        ToggleButton lock = (ToggleButton) pad.lookup("#fx-lock-xy");
        double w = surface.getBoundsInLocal().getWidth(), h = surface.getBoundsInLocal().getHeight();
        mouse(surface, MouseEvent.MOUSE_PRESSED, MouseButton.PRIMARY, w / 4, h / 4, true);
        pair(xy, 0.25, 0.75);
        mouse(surface, MouseEvent.MOUSE_DRAGGED, MouseButton.PRIMARY, w * 0.75, h * 0.9, true);
        pair(xy, 0.75, 0.1);
        mouse(surface, MouseEvent.MOUSE_DRAGGED, MouseButton.PRIMARY, -20, h + 20, true);
        pair(xy, 0, 0);
        mouse(surface, MouseEvent.MOUSE_RELEASED, MouseButton.PRIMARY, -20, h + 20, false);
        pair(xy, -1, -1);
        gesture(surface, MouseButton.SECONDARY);
        if (!lock.isSelected()) throw new AssertionError("Right click did not lock XY");
        pair(xy, 0.5, 0);
        mouse(surface, MouseEvent.MOUSE_PRESSED, MouseButton.PRIMARY, w * 0.75, h / 2, true);
        mouse(surface, MouseEvent.MOUSE_RELEASED, MouseButton.PRIMARY, w * 0.75, h / 2, false);
        pair(xy, 0.75, 0.5);
        pad.toggleFilter();
        pair(xy, 0.5, 0.5);
        pad.toggleFilter();
        pair(xy, PerformanceFx.lowPassPosition(600), 0.5);
        if (!lock.isSelected() || Math.abs(PerformanceFx.cutoffHz(xy[0]) - 600) > .001) {
            throw new AssertionError("Engine filter lost its lock or cutoff");
        }
        pad.release();
        if (lock.isSelected()) throw new AssertionError("Force release left XY locked");
        pair(xy, -1, -1);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.RIGHT);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.UP);
        pair(xy, 0.525, 0.025);
        key(pad, KeyEvent.KEY_RELEASED, KeyCode.RIGHT);
        pair(xy, 0.525, 0.025);
        key(pad, KeyEvent.KEY_RELEASED, KeyCode.UP);
        pair(xy, -1, -1);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        if (!lock.isSelected()) throw new AssertionError("Enter autorepeat toggled XY lock off");
        key(pad, KeyEvent.KEY_RELEASED, KeyCode.ENTER);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.LEFT);
        key(pad, KeyEvent.KEY_RELEASED, KeyCode.LEFT);
        pair(xy, 0.475, 0);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.ESCAPE);
        pair(xy, -1, -1);
        if (lock.isSelected()) throw new AssertionError("Escape left XY locked");
        lock.fire();
        key(lock, KeyEvent.KEY_PRESSED, KeyCode.ESCAPE);
        pair(xy, -1, -1);
        if (lock.isSelected()) throw new AssertionError("Escape on Lock XY left the pad locked");
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        key(pad, KeyEvent.KEY_RELEASED, KeyCode.ENTER);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        key(pad, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        if (lock.isSelected()) throw new AssertionError("Enter autorepeat toggled XY lock back on");
        key(pad, KeyEvent.KEY_RELEASED, KeyCode.ENTER);
        pair(xy, -1, -1);
    }

    private static void pair(double[] actual, double x, double y) {
        if (Math.abs(actual[0] - x) > 0.00001 || Math.abs(actual[1] - y) > 0.00001) {
            throw new AssertionError("XY expected " + x + "," + y + " but was " + actual[0] + "," + actual[1]);
        }
    }

    private static void key(Node target, EventType<KeyEvent> type, KeyCode code) {
        target.fireEvent(new KeyEvent(type, "", "", code, false, false, false, false));
    }

    private static void gesture(Node target, MouseButton button) {
        mouse(target, MouseEvent.MOUSE_PRESSED, button, 5, true);
        mouse(target, MouseEvent.MOUSE_DRAGGED, button, 15, true);
        mouse(target, MouseEvent.MOUSE_RELEASED, button, 15, false);
    }

    private static void mouse(Node target, EventType<MouseEvent> type, MouseButton button, double x, boolean down) {
        mouse(target, type, button, x, 5, down);
    }

    private static void mouse(Node target, EventType<MouseEvent> type, MouseButton button, double x, double y, boolean down) {
        var scene = target.localToScene(x, y);
        target.fireEvent(new MouseEvent(type, scene.getX(), scene.getY(), scene.getX(), scene.getY(), button, 1, false, false, false, false,
                down && button == MouseButton.PRIMARY, false, down && button == MouseButton.SECONDARY,
                false, false, type != MouseEvent.MOUSE_DRAGGED, new PickResult(target, scene.getX(), scene.getY())));
    }
}

/** Classpath entry point that leaves JavaFX startup to Application.launch. */
final class StripGestureLauncher {
    public static void main(String[] args) { Application.launch(StripGestureCheck.class, args); }
}
