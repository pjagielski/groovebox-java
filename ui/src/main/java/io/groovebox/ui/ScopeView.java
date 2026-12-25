package io.groovebox.ui;

import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.AudioScope;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import java.util.Arrays;

/** The master as two oscilloscope traces and a mid/side plot, with the peaks in dBFS. */
public final class ScopeView extends MonitorCanvas {
    private static final Color PLOT = Color.web("#10201c");
    private static final Color GRID = Color.web("#1e342d");
    private static final Color MAJOR = Color.web("#2f483f");
    private static final Color TEXT = Color.web("#e3f2eb");
    private static final Color QUIET = Color.web("#adc4bb");
    private static final Font SMALL = Font.font("Consolas", 11);
    private static final int POINTS = 512;

    private final StackPane node;
    private final ToggleButton freeze = new ToggleButton("Freeze");
    private final float[] stereo = new float[AudioScope.FRAMES * 2];
    private final double[] xs = new double[POINTS];
    private final double[] ys = new double[POINTS];
    private AudioEngine.LiveSession session;
    private AudioScope capture;
    private int millis = 20;
    private double gain = 1;
    private float leftPeak, rightPeak;
    private double beat = -1;

    public ScopeView(double width, double height) {
        super(width, height);
        setAccessibleText("Left and right master waveforms, stereo field and peak levels");
        var controls = new HBox(5);
        var times = new ToggleGroup();
        for (int span : new int[] {5, 10, 20}) {
            var button = new ToggleButton(span + " ms");
            button.setId("scope-" + span + "ms");
            button.setTooltip(new Tooltip("Show " + span + " ms of the stereo signal"));
            button.setToggleGroup(times);
            button.setSelected(span == millis);
            button.setOnAction(event -> {
                button.setSelected(true);
                millis = span;
                draw();
            });
            controls.getChildren().add(button);
        }
        freeze.setId("scope-freeze");
        freeze.setTooltip(new Tooltip("Hold the display while the jam keeps playing"));
        freeze.setOnAction(event -> {
            if (!freeze.isSelected() && session == null) clear();
            updateState();
        });
        HBox.setMargin(freeze, new Insets(0, 0, 0, 7));
        controls.getChildren().add(freeze);
        controls.setAlignment(Pos.CENTER_RIGHT);
        controls.setPadding(new Insets(0, 16, 0, 0));
        controls.setPrefHeight(50);
        controls.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        node = new StackPane(this, controls);
        node.setId("master-scope");
        node.getStylesheets().add(ScopeView.class.getResource("engine.css").toExternalForm());
        StackPane.setAlignment(controls, Pos.TOP_RIGHT);
        updateState();
        // a canvas made wider is blank until it is drawn again: the studio fits the scope to its window
        widthProperty().addListener(wider -> draw());
    }

    public StackPane node() { return node; }

    /** Shows what {@code next} plays, or nothing when it is null. */
    public void observe(AudioEngine.LiveSession next) {
        if (session == next) return;
        if (session != null) session.captureScope(null);
        session = next;
        capture = next == null ? null : new AudioScope();
        if (session != null) session.captureScope(capture);
        if (!freeze.isSelected()) clear();
        beat = -1;
        updateState();
    }

    /** Draws the latest samples, or only the clock when there are none, at {@code position} in beats. */
    public void refresh(double position) {
        // Freeze holds both the samples and their display gain. The transport clock keeps ticking.
        boolean moved = Playhead.sixteenth(beat) != Playhead.sixteenth(position) || Playhead.bar(beat) != Playhead.bar(position);
        beat = position;
        if (!freeze.isSelected() && capture != null && capture.copyLatest(stereo)) {
            measure();
            draw();
        } else if (moved) {
            draw();
        }
    }

    private void updateState() {
        freeze.setDisable(session == null && !freeze.isSelected());
        draw();
    }

    private void clear() {
        Arrays.fill(stereo, 0);
        leftPeak = rightPeak = 0;
        gain = 1;
    }

    private void measure() {
        leftPeak = rightPeak = 0;
        for (int i = 0; i < stereo.length; i += 2) {
            leftPeak = Math.max(leftPeak, Math.abs(stereo[i]));
            rightPeak = Math.max(rightPeak, Math.abs(stereo[i + 1]));
        }
        double peak = Math.max(leftPeak, rightPeak);
        double targetGain = peak > 0.001 ? Math.clamp(0.86 / peak, 1, 8) : 1;
        gain = targetGain < gain ? targetGain : gain + (targetGain - gain) * 0.18;
    }

    private void draw() {
        faceplate("Master scope", beat);
        playbackState(beat, freeze.isSelected());
        double divider = getWidth() - 242;
        box(16, 62, getWidth() - 32, 208, 14, SCREEN);
        line(divider, 74, divider, 258, MAJOR);

        int frames = AudioEngine.DEFAULT_SAMPLE_RATE * millis / 1_000;
        int channel = leftPeak >= rightPeak ? 0 : 1;
        int start = trigger(frames, channel, Math.max(leftPeak, rightPeak) * 0.08);
        text("Waveform", 30, 86, BOLD, TEXT);
        right(format("Auto gain ×%.1f", gain), divider - 16, 86, QUIET);
        double graphX = 52;
        double graphWidth = divider - graphX - 16;
        waveform(start, frames, 0, graphX, 97, graphWidth, 68, LEFT);
        waveform(start, frames, 1, graphX, 171, graphWidth, 68, RIGHT);
        for (int tick = 0; tick <= 4; tick++) {
            double ms = millis * tick / 4.0;
            String label = (ms == (int) ms ? Integer.toString((int) ms) : Double.toString(ms)) + " ms";
            scaleLabel(label, graphX, graphWidth, 257, tick, 4, QUIET);
        }

        double center = divider + 103;
        text("Stereo field", divider + 16, 86, BOLD, TEXT);
        stereoField(start, frames, center, 173, 65);
        center("Mid", center, 102, SMALL, QUIET);
        text("Side", center + 72, 177, SMALL, QUIET);
        center("Narrow ↑    Wide ↔", center + 9, 257, SMALL, QUIET);

        double meterWidth = getWidth() - 140;
        meter("L", 38, 291, meterWidth, leftPeak, GREEN);
        meter("R", 38, 313, meterWidth, rightPeak, BLUE);
        for (int tick = 0; tick <= 5; tick++) {
            scaleLabel(Integer.toString(-60 + tick * 12), 38, meterWidth, 336, tick, 5, SECONDARY);
        }
    }

    private void scaleLabel(String label, double x, double width, double y, int tick, int last, Color color) {
        if (tick == 0) text(label, x, y, SMALL, color);
        else if (tick == last) right(label, x + width, y, SMALL, color);
        else center(label, x + width * tick / last, y, SMALL, color);
    }

    private int trigger(int frames, int channel, double threshold) {
        int limit = AudioScope.FRAMES - frames;
        for (int i = 1; i <= limit; i++) {
            if (stereo[(i - 1) * 2 + channel] <= threshold && stereo[i * 2 + channel] > threshold) return i;
        }
        return limit;
    }

    private void waveform(int start, int frames, int channel, double x,
                          double y, double width, double height, Color color) {
        g.setFill(PLOT);
        g.fillRoundRect(x, y, width, height, 6, 6);
        g.setLineWidth(1);
        for (int tick = 0; tick <= 16; tick++) {
            g.setStroke(tick % 4 == 0 ? MAJOR : GRID);
            double mark = x + width * tick / 16;
            g.strokeLine(mark, y, mark, y + height);
        }
        line(x, y + height * .25, x + width, y + height * .25, GRID);
        line(x, y + height * .75, x + width, y + height * .75, GRID);
        g.setStroke(AXIS);
        double middle = y + height / 2;
        g.strokeLine(x, middle, x + width, middle);
        text(channel == 0 ? "L" : "R", 30, middle + 4, BOLD, color);

        int points = Math.min(frames, POINTS);
        for (int i = 0; i < points; i++) {
            int frame = start + i * (frames - 1) / (points - 1);
            xs[i] = x + width * i / (points - 1);
            ys[i] = middle - Math.clamp(stereo[frame * 2 + channel] * gain, -1, 1) * (height / 2 - 3);
        }
        trace(points, color);
    }

    private void stereoField(int start, int frames, double x, double y, double radius) {
        g.setFill(PLOT);
        g.fillOval(x - radius, y - radius, radius * 2, radius * 2);
        g.setStroke(MAJOR);
        for (int ring = 1; ring <= 4; ring++) {
            double r = radius * ring / 4;
            g.strokeOval(x - r, y - r, 2 * r, 2 * r);
        }
        double diagonal = radius / Math.sqrt(2);
        g.strokeLine(x - diagonal, y - diagonal, x + diagonal, y + diagonal);
        g.strokeLine(x + diagonal, y - diagonal, x - diagonal, y + diagonal);
        g.setStroke(AXIS);
        g.strokeLine(x - radius, y, x + radius, y);
        g.strokeLine(x, y - radius, x, y + radius);

        int points = Math.min(frames, POINTS);
        for (int i = 0; i < points; i++) {
            int frame = start + i * (frames - 1) / (points - 1);
            double left = Math.clamp(stereo[frame * 2] * gain, -1, 1);
            double right = Math.clamp(stereo[frame * 2 + 1] * gain, -1, 1);
            xs[i] = x + (left - right) * 0.5 * (radius - 3);
            ys[i] = y - (left + right) * 0.5 * (radius - 3);
        }
        trace(points, LEFT);
    }

    private void trace(int points, Color color) {
        g.setStroke(color.deriveColor(0, 1, 1, 0.11));
        g.setLineWidth(5);
        g.strokePolyline(xs, ys, points);
        g.setStroke(color);
        g.setLineWidth(1.5);
        g.strokePolyline(xs, ys, points);
        g.setLineWidth(1);
    }

    private void meter(String channel, double x, double y, double width, float peak, Color color) {
        double db = 20 * Math.log10(peak);
        text(channel, 16, y + 4, BOLD, color);
        double step = width / 60;
        for (int i = 0; i < 60; i++) {
            g.setFill(db >= i - 59 ? color : LINE);
            g.fillRect(x + i * step, y - 5, step - 2, 10);
        }
        right(peak == 0 ? "−∞ dBFS" : format("%.1f dBFS", db), getWidth() - 16, y + 4, Look.INK);
    }
}
