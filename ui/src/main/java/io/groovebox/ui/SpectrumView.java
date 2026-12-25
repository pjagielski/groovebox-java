package io.groovebox.ui;

import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.Spectrum;
import io.groovebox.audio.TrackScope;
import io.groovebox.session.EngineSource;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The tracks laid over one another by pitch, as loud as they are heard, and the mix they make as a
 * line over them: where two of them stand at the same height at the same pitch, one hides the other.
 * It is the scope's faceplate with another screen on it, and as wide as it is made.
 */
public final class SpectrumView extends MonitorCanvas {
    private static final Color GRID = Color.web("#23382f");
    private static final Color TEXT = Color.web("#e3f2eb");
    private static final Color QUIET = Color.web("#adc4bb");
    private static final Color MIX = Color.web("#e3f2eb", 0.6);
    private static final Font SMALL = Font.font("Consolas", 11);
    // as the engine page's first four, and as many again
    private static final Color[] TRACKS = {
            LEFT, Color.web("#ffab80"), Color.web("#c4a4ff"), RIGHT,
            Color.web("#fac775"), Color.web("#f29bc1"), Color.web("#c3dd7f"), Color.web("#7fd6dd"),
    };
    private static final int[] PITCHES = {50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000};
    private static final double TOP = 0;
    private static final double FLOOR = -60;
    // how fast a curve falls, in decibels a second: a kick is still there to compare the bass with
    private static final double FALL = 45;
    // how long the loudest pitch is averaged over, in seconds, so a label stays where the track is
    private static final double SETTLE = 1.2;
    private static final int LEGEND = 176;
    private static final int ROW = 20;

    private final EngineSource source;
    private final StackPane node;
    private final ToggleButton freeze = new ToggleButton("Freeze");
    private final Spectrum spectrum = new Spectrum(TrackScope.FRAMES, AudioEngine.DEFAULT_SAMPLE_RATE);
    private final float[] measured = new float[Spectrum.POINTS];
    private final float[] measuredToo = new float[Spectrum.POINTS];
    private final double[] xs = new double[Spectrum.POINTS + 2];
    private final double[] ys = new double[Spectrum.POINTS + 2];
    private AudioEngine.LiveSession session;
    private TrackScope capture;
    private int[] boundaries = {};
    private Object shown;
    private float[][] windows = {};
    // a curve for each track, and the last for the mix
    private List<Curve> curves = List.of();
    private double beat = -1;
    private long drawnAt;
    private boolean still;

    /** What is drawn of a track: its levels as they fall, and where it has been loudest of late. */
    private static final class Curve {
        final String name;
        final float[] levels = new float[Spectrum.POINTS];
        final float[] settled = new float[Spectrum.POINTS];
        int loudest = -1;

        Curve(String name) {
            this.name = name;
            Arrays.fill(levels, Spectrum.SILENCE);
            Arrays.fill(settled, Spectrum.SILENCE);
        }

        boolean silent() {
            for (float level : levels) if (level > FLOOR) return false;
            return true;
        }

        void fall(double seconds) {
            for (int i = 0; i < levels.length; i++) levels[i] = Math.max(Spectrum.SILENCE, (float) (levels[i] - FALL * seconds));
        }

        void rise(float[] next, double seconds) {
            float part = (float) Math.min(1, seconds / SETTLE);
            int peak = 0;
            for (int i = 0; i < levels.length; i++) {
                levels[i] = Math.max(levels[i], next[i]);
                settled[i] += (Math.max(next[i], (float) FLOOR - 20) - settled[i]) * part;
                if (settled[i] > settled[peak]) peak = i;
            }
            // the label moves to a pitch that is clearly louder, not to and fro between two alike
            if (loudest < 0 || settled[peak] > settled[loudest] + 1.5) loudest = peak;
            // and it is always on a top, which may move a little
            while (loudest > 0 && settled[loudest - 1] > settled[loudest]) loudest--;
            while (loudest < settled.length - 1 && settled[loudest + 1] > settled[loudest]) loudest++;
        }
    }

    /** A view of the tracks {@code source} has, whose names and mutes it shows. */
    public SpectrumView(double width, double height, EngineSource source) {
        super(width, height);
        this.source = source;
        setAccessibleText("The pitches each track sounds at, and how loud");
        freeze.setId("spectrum-freeze");
        freeze.setTooltip(new Tooltip("Hold the display while the jam keeps playing"));
        freeze.setOnAction(event -> still = false);
        var controls = new HBox(freeze);
        controls.setAlignment(Pos.CENTER_RIGHT);
        controls.setPadding(new Insets(0, 16, 0, 0));
        controls.setPrefHeight(50);
        controls.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        node = new StackPane(this, controls);
        node.setId("track-spectrum");
        node.getStylesheets().add(SpectrumView.class.getResource("engine.css").toExternalForm());
        StackPane.setAlignment(controls, Pos.TOP_RIGHT);
        // a canvas made wider is blank until it is drawn again
        widthProperty().addListener(wider -> draw());
        draw();
    }

    public StackPane node() { return node; }

    /** Shows what {@code next} plays, or nothing when it is null. */
    public void observe(AudioEngine.LiveSession next) {
        if (session == next) return;
        if (session != null) session.captureTracks(null);
        session = next;
        capture = null;
        shown = null;
        still = false;
    }

    /** Draws the tracks as they sound at {@code now}, in nanos, at {@code position} in beats. */
    public void refresh(long now, double position) {
        if (shown != source.revision()) syncTracks();
        double seconds = Math.clamp((now - drawnAt) / 1e9, 0, .1);
        drawnAt = now;
        boolean moved = Playhead.sixteenth(beat) != Playhead.sixteenth(position) || Playhead.bar(beat) != Playhead.bar(position);
        beat = position;
        if (freeze.isSelected()) {
            if (moved || !still) draw();
            still = true;
            return;
        }
        // nothing sounds and nothing is left to fall: the same picture as before
        boolean silent = true;
        for (Curve curve : curves) {
            curve.fall(seconds);
            silent &= curve.silent();
        }
        if (capture != null && capture.copyLatest(windows)) {
            for (int i = 0; i < curves.size(); i += 2) {
                boolean two = i + 1 < curves.size();
                spectrum.measure(windows[i], measured, two ? windows[i + 1] : null, measuredToo);
                // a window comes every block, whatever the display's rate
                double block = AudioEngine.DEFAULT_BLOCK_SIZE / (double) AudioEngine.DEFAULT_SAMPLE_RATE;
                curves.get(i).rise(measured, Math.max(seconds, block));
                if (two) curves.get(i + 1).rise(measuredToo, Math.max(seconds, block));
            }
            silent = false;
        }
        if (!silent || !still || moved) draw();
        still = silent;
    }

    // the tracks of the jam as it is now; a curve goes on under its name
    private void syncTracks() {
        shown = source.revision();
        int lanes = source.lanes();
        int[] next = new int[lanes + 1];
        var made = new ArrayList<Curve>();
        for (int lane = 0; lane < lanes; lane++) {
            next[lane + 1] = next[lane] + source.laneChannels(lane);
            made.add(curve(source.laneName(lane)));
        }
        made.add(curve(""));
        curves = made;
        if (session != null && (capture == null || !Arrays.equals(boundaries, next))) {
            capture = new TrackScope(next);
            windows = new float[capture.windows()][TrackScope.FRAMES];
            session.captureTracks(capture);
        }
        boundaries = next;
        still = false;
    }

    private Curve curve(String name) {
        for (Curve curve : curves) if (curve.name.equals(name)) return curve;
        return new Curve(name);
    }

    private void draw() {
        faceplate("Spectrum", beat);
        playbackState(beat, freeze.isSelected());
        double bottom = getHeight() - 16;
        box(16, 62, getWidth() - 32, bottom - 62, 14, SCREEN);
        double x = 34;
        double y = 74;
        double width = getWidth() - 34 - LEGEND - 46;
        double height = bottom - y - 26;
        g.setLineWidth(1);
        for (int pitch : PITCHES) {
            double at = Math.round(x + width * Spectrum.point(pitch) / (Spectrum.POINTS - 1)) + .5;
            line(at, y, at, y + height, GRID);
            center(pitch < 1_000 ? "" + pitch : pitch / 1_000 + "k", at, y + height + 16, SMALL, QUIET);
        }
        for (int level = (int) TOP; level >= FLOOR; level -= 12) {
            double at = Math.round(y(level, y, height)) + .5;
            line(x, at, x + width, at, level == FLOOR ? AXIS : GRID);
            right(level == 0 ? "0 dB" : "−" + -level, x + width + 34, at + 4, SMALL, QUIET);
        }
        int lanes = Math.min(curves.size() - 1, source.lanes());
        for (int lane = 0; lane < lanes; lane++) {
            if (source.heard(lane)) curve(curves.get(lane), colour(lane), x, y, width, height, true);
        }
        if (lanes >= 0) curve(curves.get(curves.size() - 1), MIX, x, y, width, height, false);
        labels(lanes, x, y, width, height);
        legend(lanes, getWidth() - LEGEND - 2, y + 8, (int) ((bottom - y - 8) / ROW));
    }

    private void curve(Curve curve, Color color, double x, double y, double width, double height, boolean filled) {
        if (curve.silent()) return;
        // it goes under the floor rather than along it
        g.save();
        g.beginPath();
        g.rect(x, y - 2, width, height + 2);
        g.clip();
        for (int i = 0; i < Spectrum.POINTS; i++) {
            xs[i] = x + width * i / (Spectrum.POINTS - 1);
            ys[i] = y + height * Math.clamp((TOP - curve.levels[i]) / (TOP - FLOOR), 0, 1.3);
        }
        if (filled) {
            xs[Spectrum.POINTS] = x + width;
            xs[Spectrum.POINTS + 1] = x;
            ys[Spectrum.POINTS] = ys[Spectrum.POINTS + 1] = y + height * 1.3;
            g.setFill(color.deriveColor(0, 1, 1, .16));
            g.fillPolygon(xs, ys, Spectrum.POINTS + 2);
        }
        g.setStroke(color);
        g.setLineWidth(filled ? 1.8 : 1.2);
        g.strokePolyline(xs, ys, Spectrum.POINTS);
        g.restore();
    }

    // each track's name where it is loudest, lower if another's is in the way
    private void labels(int lanes, double x, double y, double width, double height) {
        var rows = new LabelRows(17);
        for (int lane = 0; lane < lanes; lane++) {
            Curve curve = curves.get(lane);
            if (!source.heard(lane) || curve.loudest < 0 || curve.levels[curve.loudest] <= FLOOR) continue;
            double at = x + width * curve.loudest / (Spectrum.POINTS - 1);
            double high = y(curve.levels[curve.loudest], y, height);
            double line = rows.place(at, high, 16 + 8 * curve.name.length());
            if (line > y + height - 4) continue;
            dot(at, high, 5, colour(lane));
            dot(at, high, 2.5, SCREEN);
            g.setFont(BOLD);
            g.setStroke(SCREEN);
            g.setLineWidth(4);
            g.strokeText(curve.name, at + 11, line + 5);
            g.setLineWidth(1);
            text(curve.name, at + 11, line + 5, BOLD, colour(lane));
        }
    }

    // the tracks by colour, with the pitch each is loudest at; as many as there are lines for
    private void legend(int lanes, double x, double y, int rows) {
        int shown = lanes <= rows - 1 ? lanes : rows - 2;
        for (int lane = 0; lane < shown; lane++) {
            Curve curve = curves.get(lane);
            boolean heard = source.heard(lane);
            double line = y + lane * ROW;
            box(x, line, 9, 9, 3, heard ? colour(lane) : AXIS);
            g.setFont(BOLD);
            g.setFill(heard ? TEXT : AXIS);
            g.fillText(curve.name, x + 17, line + 9, 92);
            String loudest = !heard ? "muted" : curve.loudest < 0 || curve.silent() ? "–" : pitch(Spectrum.hertz(curve.loudest));
            right(loudest, x + LEGEND - 28, line + 9, SMALL, heard ? QUIET : AXIS);
        }
        double line = y + shown * ROW;
        if (shown < lanes) {
            text("and " + (lanes - shown) + " more", x + 17, line + 9, SMALL, QUIET);
            line += ROW;
        }
        g.setStroke(MIX);
        g.strokeLine(x, line + 4.5, x + 9, line + 4.5);
        text("master", x + 17, line + 9, BOLD, QUIET);
    }

    private static String pitch(double hertz) {
        return hertz < 1_000 ? format("%.0f Hz", hertz) : format("%.1f kHz", hertz / 1_000);
    }

    private static double y(double level, double y, double height) {
        return y + height * Math.clamp((TOP - level) / (TOP - FLOOR), 0, 1);
    }

    private static Color colour(int lane) { return TRACKS[lane % TRACKS.length]; }
}
