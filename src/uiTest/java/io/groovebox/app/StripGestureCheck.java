package io.groovebox.app;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.MouseButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;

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
        Strip stutter = Strip.momentaryZones("Stutter", List.of("20 ms", "40 ms", "80 ms", "120 ms"),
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
                if (!failures.isEmpty()) throw new AssertionError("Slider drag failed", failures.getFirst());
                System.out.println("PASS: slider gestures, XY pad, Beat Repeat lock and momentary Stutter");
                Platform.exit();
            } catch (Throwable error) { error.printStackTrace(); System.exit(1); }
        });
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
            gesture(zone, MouseButton.SECONDARY);
            mouse(zone, MouseEvent.MOUSE_RELEASED, MouseButton.PRIMARY, 5, false);
            if (stutters.getLast() != -1) throw new AssertionError("Stutter did not stop on release");
        }
        Node first = stutter.node().lookup("#fx-stutter-zone-0");
        key(first, KeyEvent.KEY_PRESSED, KeyCode.ENTER);
        if (stutters.getLast() != 0) throw new AssertionError("Enter did not start Stutter");
        key(first, KeyEvent.KEY_RELEASED, KeyCode.ENTER);
        if (stutters.getLast() != -1) throw new AssertionError("Stutter latched on Enter release");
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
