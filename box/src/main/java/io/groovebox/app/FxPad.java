package io.groovebox.app;

import io.groovebox.audio.PerformanceFx;
import io.groovebox.ui.Look;
import io.groovebox.ui.MasterFilter;
import javafx.scene.AccessibleRole;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import java.util.EnumSet;
import java.util.Locale;
import java.util.function.BiConsumer;

/** A momentary XY surface: horizontal filter, vertical dub, and an optional lock for both axes. */
final class FxPad extends Region {
    private static final EnumSet<KeyCode> ARROWS = EnumSet.of(KeyCode.LEFT, KeyCode.RIGHT, KeyCode.UP, KeyCode.DOWN);
    private final Canvas surface = new Canvas();
    private final ToggleButton lock = new ToggleButton("Lock XY");
    private final BiConsumer<Double, Double> changed;
    private final EnumSet<KeyCode> held = EnumSet.noneOf(KeyCode.class);
    private double x = 0.5, y;
    private boolean pressing, active, lockKeyDown;

    FxPad(BiConsumer<Double, Double> changed) {
        this.changed = changed;
        setId("fx-xy"); surface.setId("fx-xy-surface"); lock.setId("fx-lock-xy");
        setMinSize(160, 72); setPrefSize(390, 72); setMaxHeight(72);
        setFocusTraversable(true); setAccessibleRole(AccessibleRole.PARENT);
        setAccessibleText("Filter and Dub XY pad");
        setAccessibleHelp("Left/right: filter. Up/down: dub. Enter: lock both axes. Escape: release.");
        lock.setAccessibleText("Lock Filter and Dub"); lock.getStyleClass().add("xy-lock");
        lock.setOnAction(event -> {
            if (lock.isSelected()) publish(); else endHold();
            draw();
        });
        surface.setCursor(javafx.scene.Cursor.CROSSHAIR);
        surface.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.SECONDARY) lock.fire();
            else if (event.getButton() == MouseButton.PRIMARY) {
                requestFocus(); pressing = true; point(event.getX(), event.getY());
            }
            event.consume();
        });
        surface.setOnMouseDragged(event -> {
            if (pressing && event.isPrimaryButtonDown()) point(event.getX(), event.getY());
            event.consume();
        });
        surface.setOnMouseReleased(event -> {
            if (event.getButton() == MouseButton.PRIMARY) { pressing = false; endHold(); }
            event.consume();
        });
        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                release(); event.consume(); return;
            }
            if (event.getTarget() != this) return;
            if (ARROWS.contains(event.getCode())) {
                held.add(event.getCode()); double step = event.isShiftDown() ? 0.005 : 0.025;
                switch (event.getCode()) {
                    case LEFT -> x = clamp(x - step);
                    case RIGHT -> x = clamp(x + step);
                    case UP -> y = clamp(y + step);
                    case DOWN -> y = clamp(y - step);
                    default -> { }
                }
                publish();
            } else if (event.getCode() == KeyCode.ENTER) {
                // Keyboard autorepeat must not flip a latched effect on and off.
                if (!lockKeyDown) { lockKeyDown = true; lock.fire(); }
            }
            else return;
            event.consume();
        });
        addEventHandler(KeyEvent.KEY_RELEASED, event -> {
            if (event.getCode() == KeyCode.ENTER) { lockKeyDown = false; return; }
            if (held.remove(event.getCode())) { endHold(); event.consume(); }
        });
        focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) { pressing = false; lockKeyDown = false; held.clear(); endHold(); }
            draw();
        });
        Tooltip.install(this, new Tooltip("X: filter · Y: dub · hold to perform · Enter locks · Esc releases"));
        getChildren().addAll(surface, lock);
    }

    /** Clears the gesture and its lock, as Stop and Release FX do. */
    void release() {
        pressing = false; held.clear(); lock.setSelected(false);
        active = false; x = 0.5; y = 0; changed.accept(-1.0, -1.0); draw();
    }

    double filterPosition() { return active ? x : 0.5; }

    /** The pad's filter as the engine page switches it. */
    MasterFilter masterFilter() {
        return new MasterFilter() {
            @Override public double position() { return filterPosition(); }
            @Override public void toggle() { toggleFilter(); }
            @Override public String tells() {
                return "Toggle a 600 Hz low-pass on the Effects XY pad. The dub setting is kept.";
            }
        };
    }

    /** The engine's filter shortcut shares the pad's lock and leaves a latched dub untouched. */
    void toggleFilter() {
        x = filterPosition() == 0.5 ? PerformanceFx.lowPassPosition(600) : 0.5;
        if (x == 0.5 && y == 0) {
            release();
        } else {
            lock.setSelected(true);
            publish();
        }
    }

    private void point(double horizontal, double vertical) {
        perform(horizontal / Math.max(1, surface.getWidth()), 1 - vertical / Math.max(1, surface.getHeight()));
    }

    void perform(double filter, double dub) {
        x = clamp(filter);
        y = clamp(dub);
        publish();
    }

    private static double clamp(double value) { return Math.max(0, Math.min(1, value)); }

    private void publish() { active = true; changed.accept(x, y); draw(); }

    private void endHold() {
        if (!pressing && held.isEmpty() && !lock.isSelected() && active) release();
    }

    @Override protected void layoutChildren() {
        surface.setWidth(getWidth()); surface.setHeight(getHeight());
        lock.autosize(); lock.relocate(getWidth() - lock.getWidth() - 6, 4);
        draw();
    }

    private void draw() {
        double w = surface.getWidth(), h = surface.getHeight();
        if (w <= 0 || h <= 0) return;
        var g = surface.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        g.setFill(Look.SCREEN); g.fillRoundRect(0, 0, w, h, 12, 12);
        g.setStroke(Color.web("#30483b")); g.setLineWidth(1);
        for (double at = 24; at < w; at += 24) g.strokeLine(at, 5, at, h - 5);
        for (double at = 16; at < h; at += 16) g.strokeLine(5, at, w - 5, at);
        g.setStroke(Color.web("#678575")); g.strokeLine(w / 2, 5, w / 2, h - 5);
        g.setFont(Font.font("Consolas", 10)); g.setFill(Color.web("#a6c5b5"));
        g.setTextAlign(TextAlignment.LEFT); g.fillText("DUB ↑", 9, 14);
        g.fillText("LP ← FILTER → HP", 9, h - 7);
        g.setTextAlign(TextAlignment.CENTER);
        String filter = Math.abs(x - 0.5) < 0.0001 ? "OFF" : (x < 0.5 ? "LP " : "HP ")
                + Math.round(Math.abs(x - 0.5) * 200) + "%";
        g.fillText(active ? "FILTER " + filter + " · DUB " + Math.round(y * 100) + "%" : "FILTER OFF · DUB OFF", w / 2, 14);
        double px = Math.max(8, Math.min(w - 8, x * w));
        double py = Math.max(8, Math.min(h - 8, (1 - y) * h));
        if (active) {
            g.setFill(Color.web(Look.PLAY, 0.18)); g.fillOval(px - 12, py - 12, 24, 24);
        }
        g.setFill(active ? Color.web(Look.PLAY) : Color.web("#6c8978")); g.fillOval(px - 4, py - 4, 8, 8);
        if (isFocused()) {
            g.setStroke(Color.web(Look.PLAY)); g.setLineWidth(2); g.strokeRoundRect(1, 1, w - 2, h - 2, 12, 12);
        }
        setAccessibleText(String.format(Locale.ROOT, "Filter and Dub XY pad. Filter %.0f percent, Dub %.0f percent. %s",
                x * 100, y * 100, lock.isSelected() ? "Locked" : active ? "Held" : "Off"));
    }
}
