package io.groovebox.ui;

import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.AudioEngine.OutputBuffer;
import io.groovebox.audio.EngineMonitor;
import io.groovebox.session.EngineSource;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;

import java.util.Arrays;

/** A page of the playing channels, the master chain and a separate experiment with a full queue. */
public final class EngineView {
    static final int LANES = 4;
    private final EngineSource source;
    private final MasterFilter filterSwitch;
    private final EngineDiagram diagram;
    private final Pane root;
    private final HBox controls = new HBox(7);
    private final ToggleButton[] mute = new ToggleButton[LANES];
    private final Button previous = new Button("‹");
    private final Button next = new Button("›");
    private final Label page = new Label();
    private final HBox pages = new HBox(5, previous, page, next);
    private final ToggleButton filter = new ToggleButton();
    private final ToggleButton java = new ToggleButton("Java");
    private final ToggleButton actual = new ToggleButton("Live");
    private final Button stall = new Button("50 ms stall");
    private final ToggleGroup sizes = new ToggleGroup();
    private final boolean[] heard = new boolean[LANES];
    private int first;
    private int[] boundaries = {};
    private Object shown;
    private AudioEngine.LiveSession live;
    private EngineMonitor monitor;
    private BufferStall model;
    private long stalledAt;
    private boolean redraw;

    /**
     * A page that shows {@code source}. A mute button calls {@code changed} after muting, and the PCM
     * stage calls {@code openScope}.
     */
    public EngineView(double width, double height, EngineSource source, MasterFilter filterSwitch, Runnable changed,
                      Runnable openScope) {
        this.source = source;
        this.filterSwitch = filterSwitch;
        diagram = new EngineDiagram(width, height);
        root = new Pane(diagram);
        root.setId("engine-view");
        root.setPrefSize(width, height);
        root.setMaxSize(width, height);
        var css = EngineView.class.getResource("engine.css").toExternalForm();
        root.getStylesheets().add(css);
        controls.getStylesheets().add(css);
        root.getChildren().addAll(java, pages, filter);
        java.setId("engine-java");
        java.setTooltip(new Tooltip("Show the render loop from AudioEngine.LiveSession"));
        java.relocate(width - 76, 11);
        java.setOnAction(event -> shown = null);
        pages.setAlignment(Pos.CENTER);
        pages.relocate(147, 11);
        previous.setId("engine-previous");
        next.setId("engine-next");
        previous.setAccessibleText("Previous tracks");
        next.setAccessibleText("Next tracks");
        previous.setOnAction(event -> turn(-1));
        next.setOnAction(event -> turn(1));
        for (int i = 0; i < LANES; i++) {
            int lane = i;
            ToggleButton button = new ToggleButton("M");
            mute[i] = button;
            button.getStyleClass().add("engine-mute");
            button.setId("engine-mute-" + i);
            button.setOnAction(event -> {
                source.setMuted(first + lane, button.isSelected());
                changed.run();
            });
            root.getChildren().add(button);
        }
        filter.setId("engine-filter");
        filter.setAccessibleText("Master filter");
        filter.setTooltip(new Tooltip(filterSwitch.tells()));
        filter.setPrefSize(113, EngineDiagram.STAGE_HEIGHT);
        filter.relocate(367, EngineDiagram.STAGE_Y);
        filter.setOnAction(event -> filterSwitch.toggle());
        var pcm = new Button();
        pcm.setId("engine-pcm");
        pcm.setAccessibleText("PCM 16 – open master scope");
        pcm.setTooltip(new Tooltip("Open Scope to inspect the stereo output"));
        pcm.setPrefSize(EngineDiagram.PCM_WIDTH, EngineDiagram.STAGE_HEIGHT);
        pcm.relocate(EngineDiagram.PCM_X, EngineDiagram.STAGE_Y);
        pcm.visibleProperty().bind(java.selectedProperty().not());
        pcm.setOnAction(event -> openScope.run());
        root.getChildren().add(pcm);
        setupExperiment();
    }

    private void setupExperiment() {
        controls.setId("engine-controls");
        controls.setAlignment(Pos.CENTER_RIGHT);
        HBox.setHgrow(controls, Priority.ALWAYS);
        actual.setToggleGroup(sizes);
        actual.setSelected(true);
        actual.setId("engine-live");
        actual.setTooltip(new Tooltip("Return to the actual Java Sound queue"));
        actual.setOnAction(event -> choose(null));
        controls.getChildren().addAll(actual, new Label("Buffer simulation"));
        for (OutputBuffer size : OutputBuffer.values()) {
            var button = new ToggleButton(Integer.toString(size.blocks()));
            button.setId("engine-blocks-" + size.blocks());
            button.setToggleGroup(sizes);
            button.setUserData(size);
            button.setTooltip(new Tooltip("Simulate " + size.blocks() + " full blocks without changing playback"));
            button.setOnAction(event -> choose(size));
            controls.getChildren().add(button);
        }
        stall.setId("engine-stall");
        stall.setTooltip(new Tooltip("Model 50 ms without writes, slowed down 40×. Audio keeps playing."));
        stall.setOnAction(event -> {
            stalledAt = System.nanoTime();
            stall.setDisable(true);
            redraw = true;
        });
        controls.getChildren().addAll(new Label("blocks"), stall);
        choose(null);
    }

    private void choose(OutputBuffer size) {
        sizes.getToggles().forEach(b -> b.setSelected(b.getUserData() == size));
        model = size == null ? null : new BufferStall(size);
        stalledAt = 0;
        redraw = true;
        stall.setDisable(model == null);
    }

    public Pane node() { return root; }

    /** The buffer experiment's buttons, for the transport bar. */
    public HBox controls() { return controls; }

    /** Shows the render loop's code in place of the signal, or the signal again. */
    public void showCode(boolean selected) {
        java.setSelected(selected);
        shown = null;
    }

    /** Shows what {@code next} plays, or nothing when it is null. */
    public void observe(AudioEngine.LiveSession next) {
        if (next != live) {
            if (live != null) live.captureEngine(null);
            live = next;
            monitor = null;
        }
        shown = null;
    }

    private void turn(int direction) {
        first += direction * LANES;
        shown = null;
    }

    private void syncTracks() {
        shown = source.revision();
        int lanes = source.lanes();
        int lastPage = (lanes - 1) / LANES;
        first = Math.clamp(first, 0, lastPage * LANES);
        int count = Math.min(LANES, lanes - first);
        pages.setVisible(lastPage > 0 && !java.isSelected());
        previous.setDisable(first == 0);
        next.setDisable(first + count == lanes);
        page.setText((first / LANES + 1) + " / " + (lastPage + 1));
        filter.setVisible(!java.isSelected());
        filter.setDisable(live == null);
        for (int i = 0; i < LANES; i++) {
            mute[i].setVisible(i < count && !java.isSelected());
            if (i >= count) continue;
            String name = source.laneName(first + i);
            mute[i].setSelected(source.muted(first + i));
            mute[i].setAccessibleText("Mute " + name);
            if (mute[i].getTooltip() == null) mute[i].setTooltip(new Tooltip());
            mute[i].getTooltip().setText("Mute " + name);
            mute[i].relocate(223, EngineDiagram.laneY(i, count) - 13);
            heard[i] = source.heard(first + i);
        }
        int[] ranges = new int[count + 1];
        int channel = 0;
        for (int i = 0; i < first + count; i++) {
            if (i >= first) ranges[i - first] = channel;
            channel += source.laneChannels(i);
        }
        ranges[count] = channel;
        boolean moved = !Arrays.equals(boundaries, ranges);
        boundaries = ranges;
        if (live != null && (monitor == null || moved)) {
            monitor = monitorOf(ranges);
            live.captureEngine(monitor);
        }
    }

    /** What listens to the tracks between {@code boundaries}, or null when there are none, as in a script with no track. */
    static EngineMonitor monitorOf(int[] boundaries) {
        return boundaries.length < 2 ? null : new EngineMonitor(boundaries);
    }

    /** Draws the page at {@code now} in nanos and {@code beat}, with the output line's {@code readings}. */
    public void refresh(long now, double beat, AudioEngine.AudioDiagnostics readings) {
        if (live == null && shown == source.revision() && !redraw) return;
        if (shown != source.revision()) syncTracks();
        double elapsed = stalledAt == 0 ? 0 : Math.clamp(
                (System.nanoTime() - stalledAt) / 1_000_000.0 / BufferStall.SLOWDOWN, 0, BufferStall.PAUSE_MS);
        redraw = stalledAt != 0 && elapsed < BufferStall.PAUSE_MS;
        if (elapsed >= BufferStall.PAUSE_MS) stall.setDisable(false);
        double position = live == null ? 0.5 : filterSwitch.position();
        filter.setSelected(position != 0.5);
        var block = monitor == null ? null : monitor.latest();
        diagram.header(beat, pages.isVisible());
        if (java.isSelected()) diagram.code();
        else diagram.signal(source, first, boundaries.length - 1, heard, block, position, now);
        diagram.stats(block, readings, model, elapsed);
    }
}
