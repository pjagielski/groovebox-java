package io.groovebox.app;

import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.EngineMonitor;
import io.groovebox.audio.PerformanceFx;
import io.groovebox.session.Session;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** The signal diagram. Only the moving dots are decorative, the traces come from one block. */
final class EngineDiagram extends MonitorCanvas {
    static final int PCM_X = 661;
    static final int PCM_WIDTH = 153;
    static final int STAGE_Y = 72;
    static final int STAGE_HEIGHT = 148;
    private static final Color PAPER = Color.web("#fbfaf5");
    private static final Color TILE = Color.web("#20352f");
    private static final Color MUTED = Color.web("#1a2c27");
    private static final Color LABEL = Color.web("#e3f2eb");
    private static final Color DETAIL = Color.web("#adc4bb");
    private static final Color PEACH = Color.web("#ffab80");
    private static final Color QUEUE = Color.web("#9adbc2");
    private static final Color ACTIVE_FILTER = Color.web("#473125");
    private static final Color IDLE_FILTER = Color.web("#1c3c34");
    private static final Color[] TRACES = {LEFT, PEACH, Color.web("#c4a4ff"), RIGHT};
    private static final Font SUM = Font.font("System", FontWeight.BOLD, 20);
    private static final int CENTER = 146;
    private static final String FORMAT = format("%.1f kHz  ·  %d frames",
            AudioEngine.DEFAULT_SAMPLE_RATE / 1000.0, AudioEngine.DEFAULT_BLOCK_SIZE);
    private static final String BYTES = format("%,d B", AudioEngine.DEFAULT_BLOCK_SIZE * 4);

    EngineDiagram(double width, double height) {
        super(width, height);
        setAccessibleText("Track waveforms, master filter, limiter, PCM output and Java Sound queue");
    }

    void header(double beat, boolean pages) {
        faceplate("Audio engine", beat);
        if (!pages) playbackState(beat, false);
        right(FORMAT, 729, 29, SECONDARY);
        box(1, 50, getWidth() - 2, 192, 0, SCREEN);
    }

    static int laneY(int lane, int count) {
        return CENTER + (2 * lane - count + 1) * 22;
    }

    void signal(Session session, int first, int count, boolean[] heard, EngineMonitor.Block block,
                double filter, long now) {
        double phase = now / 600_000_000.0;
        boolean signal = false;
        for (int i = 0; i < count; i++) {
            int y = laneY(i, count);
            Color color = heard[i] ? TRACES[i] : Look.QUIET_INK;
            box(16, y - 19, 244, 38, 7, heard[i] ? TILE : MUTED);
            box(16, y - 16, 3, 32, 3, color);
            g.setFont(BOLD);
            g.setFill(heard[i] ? LABEL : DETAIL);
            g.fillText(session.tracks().get(first + i).name(), 28, y + 5, 68);
            double peak = trace(block == null ? null : block.track(i), 103, y, 108, 14, color, AXIS);
            g.setStroke(color.deriveColor(0, 1, 1, .6));
            g.setLineWidth(1.4);
            g.beginPath();
            g.moveTo(260, y);
            g.bezierCurveTo(280, y, 300, CENTER, 320, CENTER);
            g.stroke();
            g.setLineWidth(1);
            if (peak > .0001) {
                double t = (phase + i * .23) % 1;
                dot(260 + t * 60, y + (CENTER - y) * t * t * (3 - 2 * t), 2 + Math.min(2, peak * 5), color);
                signal = true;
            }
        }
        line(320, CENTER, 367, CENTER, LEFT);
        if (signal) dot(320 + phase % 1 * 47, CENTER, 3, LEFT);
        dot(320, CENTER, 18, GREEN);
        center("Σ", 320, CENTER + 7, SUM, Color.WHITE);
        center("Mix", 320, CENTER + 36, MONO, DETAIL);
        stage(367, 113, "Master FX", filter != .5 ? ACTIVE_FILTER : IDLE_FILTER);
        stage(514, 113, "Limiter", TILE);
        stage(PCM_X, PCM_WIDTH, "PCM 16", TILE);
        arrow(490, CENTER, DETAIL);
        arrow(637, CENTER, DETAIL);
        filterCurve(filter);
        limiterCurve(block);
        line(792, 94, 800, 86, DETAIL);
        line(794, 86, 800, 86, DETAIL);
        line(800, 86, 800, 92, DETAIL);
        box(PCM_X + 7, 104, PCM_WIDTH - 14, 84, 10, SCREEN);
        trace(block == null ? null : block.left(), 688, 127, 112, 16, LEFT, AXIS);
        trace(block == null ? null : block.right(), 688, 166, 112, 16, RIGHT, AXIS);
        text("L", 674, 131, MONO, LEFT);
        text("R", 674, 170, MONO, RIGHT);
        if (session.masterMuted()) center("Master muted", 738, 207, MONO, PEACH);
        else center(BYTES, 738, 207, MONO, DETAIL);
    }

    private void stage(int x, int width, String name, Color fill) {
        box(x, STAGE_Y, width, STAGE_HEIGHT, 9, fill);
        center(name, x + width / 2.0, 94, BOLD, LABEL);
    }

    private double trace(float[] samples, double x, double y, double width, double height, Color color, Color axis) {
        line(x, y, x + width, y, axis);
        if (samples == null) return 0;
        double peak = 0;
        for (float sample : samples) peak = Math.max(peak, Math.abs(sample));
        if (peak < .0001) return 0;
        double scale = height / Math.max(peak, .075);
        g.setStroke(color);
        g.setLineWidth(1.25);
        g.beginPath();
        g.moveTo(x, y - samples[0] * scale);
        for (int i = 1; i < samples.length; i++) {
            g.lineTo(x + i * width / (samples.length - 1), y - samples[i] * scale);
        }
        g.stroke();
        g.setLineWidth(1);
        return peak;
    }

    private void grid(int x) {
        for (int i = 0; i <= 4; i++) {
            line(x, 110 + i * 18, x + 88, 110 + i * 18, AXIS);
            line(x + i * 22, 110, x + i * 22, 182, AXIS);
        }
    }

    private void filterCurve(double position) {
        grid(380);
        boolean off = position == .5;
        double hz = PerformanceFx.cutoffHz(position);
        double cutoff = Math.log(hz / 20) / Math.log(1000);
        Color color = off ? LEFT : PEACH;
        g.setStroke(color);
        g.setLineWidth(2);
        g.beginPath();
        for (int i = 0; i <= 88; i++) {
            double slope = (i / 88.0 - cutoff) * (position > .5 ? -16 : 16);
            double y = off ? 117 : 116 + 63 / (1 + Math.exp(-slope));
            if (i == 0) g.moveTo(380, y); else g.lineTo(380 + i, y);
        }
        g.stroke();
        g.setLineWidth(1);
        dot(off ? 461 : 380 + 88 * cutoff, off ? 117 : 147.5, 3.5, color);
        center(off ? "Filter off" : (position > .5 ? "HP " : "LP ") + Math.round(hz) + " Hz",
                424, 207, MONO, color);
    }

    private void limiterCurve(EngineMonitor.Block block) {
        grid(527);
        g.setStroke(PEACH);
        g.setLineWidth(2);
        g.strokePolyline(new double[]{527, 580, 615}, new double[]{181, 116, 116}, 3);
        g.setLineWidth(1);
        double gain = block == null ? 1 : block.limiterGain();
        if (block != null) {
            double level = 0;
            for (float value : block.left()) level = Math.max(level, Math.abs(value));
            for (float value : block.right()) level = Math.max(level, Math.abs(value));
            double input = level / gain;
            dot(527 + Math.min(88, 53 * input), 181 - Math.min(65, 65 * input), 4, PEACH);
        }
        center(block == null ? "— dB" : format("%.1f dB", 20 * Math.log10(gain)), 570, 207, MONO, PEACH);
    }

    void stats(EngineMonitor.Block block, AudioEngine.AudioDiagnostics live, BufferStall model, double elapsed) {
        double render = live == null ? Double.NaN : live.renderMillis();
        text("Render", 18, 268, BOLD, Look.INK);
        right(format("%s / %.2f ms", Double.isNaN(render) ? "—" : format("%.2f", render), BufferStall.BLOCK_MS),
                304, 268, SECONDARY);
        box(18, 277, 286, 8, 3, LINE);
        if (!Double.isNaN(render)) {
            double fill = Math.min(1, render / BufferStall.BLOCK_MS);
            box(18, 277, fill * 286, 8, 3, fill == 1 ? ORANGE : GREEN);
        }
        int voices = block == null ? 0 : block.activeVoices();
        int max = AudioEngine.DEFAULT_MAX_VOICES;
        text("Active voices", 18, 313, BOLD, Look.INK);
        right(voices + " / " + max, 304, 313, SECONDARY);
        for (int i = 0; i < max; i++) box(18 + i * 9, 322, 7, 12, 2, i < voices ? BLUE : LINE);
        line(325.5, 258, 325.5, 338, LINE);
        double capacity = model != null ? model.capacity() : live != null ? live.bufferMillis() : 0;
        double queued = model != null ? model.remaining(elapsed) : live != null ? live.queuedMillis() : 0;
        text(model == null ? "SourceDataLine" : "Simulated queue", 347, 268, BOLD, Look.INK);
        right(capacity == 0 ? "— ms" : format("%.1f / %.1f ms", queued, capacity), 812, 268, SECONDARY);
        queue(capacity, queued, model == null && block != null ? block.recent() : null);
        String note;
        if (model == null) note = live == null ? "Press Play to see the output queue" : "Queued audio · Java Sound";
        else if (elapsed == 0) note = "Full buffer · press 50 ms stall to simulate a pause";
        else if (elapsed < BufferStall.PAUSE_MS) note = format("No writes · %.1f / 50 ms · 40× slower", elapsed);
        else note = model.gap() > 0 ? format("Queue empty · %.1f ms gap", model.gap())
                : format("No gap · %.1f ms left", queued);
        text(note, 347, 337, MONO, model != null && queued == 0 ? ORANGE : SECONDARY);
    }

    private void queue(double capacity, double queued, float[] peaks) {
        double width = 410, end = 347 + width;
        double blocks = capacity / BufferStall.BLOCK_MS;
        if (capacity <= 0) {
            box(347, 279, width, 36, 4, LINE);
        } else {
            // Some devices grant a non-integral number of the requested blocks.
            int count = Math.min(32, (int) Math.ceil(blocks - .000001));
            double stride = width / Math.min(32, blocks);
            double start = end - width * queued / capacity;
            for (int i = 0; i < count; i++) {
                double x = Math.max(347, end - (i + 1) * stride);
                double right = end - i * stride - 3;
                if (right <= x) continue;
                box(x, 279, right - x, 36, 4, LINE);
                double fill = Math.max(x, start);
                if (right <= fill) continue;
                box(fill, 279, right - fill, 36, 4, i == 0 ? GREEN : QUEUE);
            }
            if (peaks != null) {
                // New audio enters on the left. The oldest samples leave at the speaker.
                double bin = stride / EngineMonitor.BINS;
                for (int i = 0; i < peaks.length; i++) {
                    double x = start + (i + .5) * bin;
                    if (x >= end) break;
                    double within = (end - x) % stride;
                    if (within < 4 || stride - within < 2) continue;
                    int age = i / EngineMonitor.BINS;
                    int binInBlock = EngineMonitor.BINS - 1 - i % EngineMonitor.BINS;
                    double level = Math.min(1, peaks[age * EngineMonitor.BINS + binInBlock]);
                    double height = 1 + Math.sqrt(level) * 28;
                    g.setFill(x > end - stride ? PAPER : Look.CELL_OFF);
                    g.fillRect(x - .5, 297 - height / 2, 1.2, height);
                }
            }
        }
        arrow(763, 297, SECONDARY);
        g.setFill(SECONDARY);
        g.fillPolygon(new double[]{786, 791, 798, 798, 791, 786},
                new double[]{293, 293, 287, 307, 301, 301}, 6);
        g.setStroke(queued > 0 ? GREEN : Look.BODY_EDGE);
        g.setLineWidth(1.7);
        for (int r : new int[]{7, 12}) g.strokeArc(798 - r, 297 - r, 2 * r, 2 * r, -50, 100, ArcType.OPEN);
        g.setLineWidth(1);
    }

    void code() {
        String[] source = {"renderer.renderNext(mix);", "limiter.process(mix, blockSize);",
                "int bytes = encodePcm16(mix, blockSize, pcm);", "writeFully(line, pcm, bytes);"};
        String[] notes = {"Mix voices and apply effects", "Limit both channels together",
                "512 stereo frames → 2,048 bytes", "Wait for space in the output line"};
        text("AudioEngine.LiveSession.render()", 20, 78, BOLD, LABEL);
        for (int i = 0; i < source.length; i++) {
            box(16, 89 + i * 36, 798, 32, 5, TILE);
            text(source[i], 30, 110 + i * 36, MONO, LEFT);
            text(notes[i], 461, 110 + i * 36, MONO, DETAIL);
        }
    }

    private void arrow(double x, double y, Color color) {
        line(x, y, x + 13, y, color);
        line(x + 9, y - 4, x + 13, y, color);
        line(x + 9, y + 4, x + 13, y, color);
    }
}
