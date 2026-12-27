package io.groovebox.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.Locale;

/** Engine and Scope share the same faceplate, playback clock and stereo display colours. */
abstract class MonitorCanvas extends Canvas {
    static final Color LINE = Color.web("#dcdacf");
    static final Color SECONDARY = Color.web("#656961");
    static final Color GREEN = Color.web("#087762");
    static final Color ORANGE = Color.web("#b74620");
    static final Color BLUE = Color.web("#2a6ca0");
    static final Color SCREEN = Color.web("#152521");
    static final Color AXIS = Color.web("#466057");
    static final Color LEFT = Color.web("#7df0c0");
    static final Color RIGHT = Color.web("#8acbff");
    static final Font MONO = Font.font("Consolas", 12);
    static final Font BOLD = Font.font("System", FontWeight.BOLD, 13);
    private static final Font TITLE = Font.font("System", FontWeight.BOLD, 17);
    private static final Color BACKGROUND = Color.web("#f5f3ed");
    private static final Color CURRENT_STEP = Color.web(Look.PLAY);
    final GraphicsContext g = getGraphicsContext2D();

    MonitorCanvas(double width, double height) {
        super(width, height);
        setMouseTransparent(true);
    }

    final void faceplate(String title, double beat) {
        g.clearRect(0, 0, getWidth(), getHeight());
        box(0, 0, getWidth(), getHeight(), 12, BACKGROUND);
        g.setStroke(Look.BODY_EDGE);
        g.strokeRoundRect(.5, .5, getWidth() - 1, getHeight() - 1, 12, 12);
        text(title, 17, 31, TITLE, Look.INK);
        int step = Playhead.sixteenth(beat);
        for (int i = 0; i < Playhead.SIXTEENTHS; i++) {
            box(283 + i * 12, 20, 9, 10, 2, i == step ? CURRENT_STEP : i % 4 == 0 ? Look.BODY_EDGE : LINE);
        }
        text(beat < 0 ? "—.——" : format("%d.%02d", Playhead.bar(beat) + 1, step + 1), 489, 29, MONO, Look.INK);
        line(16, 49.5, getWidth() - 16, 49.5, LINE);
    }

    final void playbackState(double beat, boolean frozen) {
        if (frozen) box(149, 21, 8, 8, 2, ORANGE);
        else dot(153, 25, 3.5, beat < 0 ? Look.QUIET_INK : GREEN);
        text(frozen ? "Frozen" : beat < 0 ? "Stopped" : "Playing", 165, 29, MONO, SECONDARY);
    }

    final void box(double x, double y, double w, double h, double radius, Color color) {
        g.setFill(color);
        g.fillRoundRect(x, y, w, h, radius, radius);
    }

    final void dot(double x, double y, double r, Color color) {
        g.setFill(color);
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
    }

    final void line(double x, double y, double x2, double y2, Color color) {
        g.setStroke(color);
        g.strokeLine(x, y, x2, y2);
    }

    final void text(String s, double x, double y, Font font, Color color) {
        g.setFont(font);
        g.setFill(color);
        g.fillText(s, x, y);
    }

    final void center(String s, double x, double y, Font font, Color color) {
        g.setTextAlign(TextAlignment.CENTER);
        text(s, x, y, font, color);
        g.setTextAlign(TextAlignment.LEFT);
    }

    final void right(String s, double x, double y, Color color) {
        right(s, x, y, MONO, color);
    }

    final void right(String s, double x, double y, Font font, Color color) {
        g.setTextAlign(TextAlignment.RIGHT);
        text(s, x, y, font, color);
        g.setTextAlign(TextAlignment.LEFT);
    }

    static String format(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }
}
