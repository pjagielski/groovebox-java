package io.groovebox.app;

import io.groovebox.ui.Look;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.util.Locale;

/** The six phrases share the transport row so the controls being played remain in sight. */
final class ShowcaseBar extends HBox {
    private static final Color TRACK = Color.web(Look.CHIP_OFF);
    private static final Color PLAYED = Color.web(Look.PLAY);
    private final Label caption = new Label();
    private final Label time = new Label();
    private final Canvas timeline = new Canvas(1, 5);
    private int second = -1;

    ShowcaseBar(Runnable takeOver) {
        super(18);
        setId("showcase-bar");
        setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(this, Priority.ALWAYS);
        var title = new Label("SHOWCASE");
        title.setStyle("-fx-text-fill: #a63d1d; -fx-font: bold 12px Consolas;");
        caption.setId("showcase-caption");
        caption.setStyle("-fx-text-fill: #2c2c2a; -fx-font-size: 13px; -fx-font-weight: bold;");
        caption.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(caption, Priority.ALWAYS);
        time.setStyle("-fx-text-fill: #53544d; -fx-font: 12px Consolas;");
        var line = new HBox(12, title, caption, time);
        line.setAlignment(Pos.CENTER_LEFT);
        timeline.setManaged(false);
        var track = new Pane(timeline);
        track.setPrefHeight(timeline.getHeight());
        timeline.widthProperty().bind(track.widthProperty());
        var progress = new VBox(7, line, track);
        progress.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(progress, Priority.ALWAYS);
        var take = new Button("Take over");
        take.setId("take-over");
        take.setFocusTraversable(false);
        take.setTooltip(new Tooltip("Keep playing this demo yourself. Back returns to your session."));
        take.setStyle("-fx-background-color: #1c6b59; -fx-text-fill: white; -fx-background-radius: 16;"
                + "-fx-font-size: 13px; -fx-padding: 6 16; -fx-cursor: hand;");
        take.setOnAction(event -> takeOver.run());
        getChildren().addAll(progress, take);
    }

    void show(Showcase score, double bpm) {
        caption.setText(score.cue().caption);
        int now = (int) (score.beat() * 60 / bpm);
        if (now != second) {
            second = now;
            time.setText(String.format(Locale.ROOT, "0:%02d / 0:%02d", now, (int) (Showcase.LENGTH * 60 / bpm)));
        }
        var g = timeline.getGraphicsContext2D();
        double width = timeline.getWidth() / Showcase.LENGTH;
        g.clearRect(0, 0, timeline.getWidth(), 5);
        for (int start = 0; start < Showcase.LENGTH; start += 16) {
            int beats = Math.min(16, Showcase.LENGTH - start);
            double length = Math.max(0, beats * width - 4);
            g.setFill(TRACK);
            g.fillRoundRect(start * width, 0, length, 5, 5, 5);
            g.setFill(PLAYED);
            double fraction = Math.clamp((score.beat() - start) / beats, 0, 1);
            g.fillRoundRect(start * width, 0, length * fraction, 5, 5, 5);
        }
    }
}
