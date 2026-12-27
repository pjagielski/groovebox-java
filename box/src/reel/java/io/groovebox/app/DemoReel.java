package io.groovebox.app;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.EventType;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Slider;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Polygon;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Films the box for the README: three scenes, each a run of the box of its own, joined into
 * {@code build/reel/demo.mp4}. In each the reel works the box the way a hand would - Play, a
 * knob, the mixer, the master effects - while ffmpeg records the part of the screen it is on.
 *
 * <p>The sound is not taken from the speakers. The box keeps its own tape ({@code --record}), and
 * the tape and the film are both timed by the clock, so each scene's two halves are cut together
 * afterwards.
 *
 * <p>Nothing in the box knows it is being filmed. The reel finds the controls in the window by
 * the names they already have and sends them the mouse events a hand would. The pointer in the
 * film is drawn by the reel, since the real one never moves.
 *
 * <p>The hip-hop and dancehall scenes play the demos of those names, or a saved session given
 * with {@code --hip-hop <file>} and {@code --dancehall <file>}: a session can bring a drum kit
 * and loops of its own, which a demo written in code cannot.
 *
 * <p>Needs a display, an audio device and ffmpeg on the path. With {@code --silent} it never
 * presses Play: the films show where everything is, and nothing sounds.
 */
public final class DemoReel {
    private static final double FRAME_RATE = 30;
    private static final Path OUT = Path.of("build", "reel");
    private static final List<String> SCENES = List.of("disco", "hip-hop", "dancehall");
    // A block is on the tape when it is made and in the speakers a little later. Measured on the
    // films: without this the first sound came 30 to 60 ms before the Play button was seen to
    // change, and with it up to 30 ms after.
    private static final double HEARD_SECONDS = 0.06;

    private final String name;
    private final boolean sound;
    // the session the scene was started on, or null when it loads its demo from the menu
    private final String session;
    private Stage stage;
    private Scene scene;
    private Polygon pointer;
    private Process filming;
    // when Play was last pressed, and how long a beat of that jam is: the script counts in beats
    private long playedNanos;
    private double beatSeconds;

    private DemoReel(String name, boolean sound, String session) {
        this.name = name;
        this.sound = sound;
        this.session = session;
    }

    static void main(String[] args) throws Exception {
        List<String> given = List.of(args);
        boolean sound = !given.contains("--silent");
        Files.createDirectories(OUT);
        int scene = given.indexOf("--scene");
        if (scene < 0) {
            everyScene(given, sound);
            return;
        }
        String name = given.get(scene + 1);
        String session = after(given, "--" + name);
        // a new name every time: Windows gives a file made again under an old name its old
        // creation time, and that time is what the tape is lined up by
        Path tape = OUT.resolve("tape-" + name + "-" + System.currentTimeMillis() + ".wav");
        Path film = OUT.resolve("film-" + name + ".mkv");
        DemoReel reel = new DemoReel(name, sound, session);
        Thread director = new Thread(() -> reel.direct(film), "reel-director");
        director.setDaemon(true);
        director.start();
        if (session == null) {
            Application.launch(Groovebox.class, "--record", tape.toString());
        } else {
            Application.launch(Groovebox.class, "--record", tape.toString(), "--config", session);
        }
        director.join(5_000);
        if (sound) {
            cut(film, tape, OUT.resolve("scene-" + name + ".mkv"));
        }
        System.exit(0);
    }

    /**
     * Every scene in turn, each in a box of its own - a JavaFX application starts once in the
     * life of a JVM, and a session with its own drum kit is opened by starting on it - and then
     * the scenes joined end to end.
     */
    private static void everyScene(List<String> given, boolean sound) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        for (String name : SCENES) {
            List<String> command = new ArrayList<>(List.of(java, "--enable-native-access=ALL-UNNAMED",
                    "-cp", System.getProperty("java.class.path"), DemoReel.class.getName(), "--scene", name));
            command.addAll(given);
            if (new ProcessBuilder(command).inheritIO().start().waitFor() != 0) {
                throw new IllegalStateException("The " + name + " scene failed");
            }
        }
        if (sound) {
            join(OUT.resolve("demo.mp4"));
        }
    }

    private static String after(List<String> given, String option) {
        int index = given.indexOf(option);
        return index >= 0 && index + 1 < given.size() ? given.get(index + 1) : null;
    }

    // ---- the script

    private void direct(Path film) {
        try {
            open();
            switch (name) {
                case "disco" -> disco(film);
                case "hip-hop" -> hipHop(film);
                case "dancehall" -> dancehall(film);
                default -> throw new IllegalArgumentException("No scene is called " + name);
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
        } finally {
            stopFilming();
            Platform.exit();
        }
    }

    /** The demo the box has had longest, and the first thing a hand reaches for: the lead's filter. */
    private void disco(Path film) throws Exception {
        load("Disco in A minor");
        chip("lead");
        pause(0.4);
        startFilming(film);
        pause(1.0);
        play(120);
        glideTo(knob(1), 0.6);
        untilBeat(8);
        turn(knob(1), 0.4, 4 * beatSeconds);
        turn(knob(1), -0.4, 4 * beatSeconds);
        untilBeat(16);
        stop();
        // long enough for the echo to be heard going
        pause(1.5);
    }

    /** The mixer and the master effects: a track out, a track alone, a sweep across the pad, a beat repeat. */
    private void hipHop(Path film) throws Exception {
        if (session == null) {
            load("Hip-hop in C minor");
        }
        click(byId("view-mixer"));
        pause(0.4);
        startFilming(film);
        pause(1.0);
        play(92);
        untilBeat(3.5);
        click(byId("mixer-mute-2"));
        untilBeat(7.5);
        click(byId("mixer-mute-2"));
        click(byId("mixer-solo-3"));
        untilBeat(11.5);
        click(byId("mixer-solo-3"));
        click(byId("view-effects"));
        Node pad = byId("fx-xy-surface");
        glideTo(pad, 0.3);
        untilBeat(12.5);
        sweep(pad, 0.15, 0.75, 0.9, 0.2, 5 * beatSeconds);
        Node beatRepeat = byId("fx-beat-repeat-zone-1");
        glideTo(beatRepeat, 0.25);
        untilBeat(18);
        hold(beatRepeat, 2 * beatSeconds);
        untilBeat(24);
        stop();
        pause(1.5);
    }

    /** The lead's FX page: the lead crushed and let go again, then its echo turned up. */
    private void dancehall(Path film) throws Exception {
        if (session == null) {
            load("Dancehall in G minor");
        }
        chip("lead");
        click(toggle("fx"));
        pause(0.4);
        startFilming(film);
        pause(1.0);
        play(100);
        glideTo(knob(2), 0.6);
        untilBeat(4);
        turn(knob(2), 0.5, 4 * beatSeconds);
        turn(knob(2), -0.5, 3 * beatSeconds);
        untilBeat(12);
        turn(knob(0), 0.3, 3 * beatSeconds);
        untilBeat(16);
        stop();
        // long enough for the echo and the room to die away
        pause(2.5);
    }

    // ---- what the script is written in

    /** Waits for the box's window, moves it to a known place and keeps it in front of everything. */
    private void open() throws Exception {
        for (int attempt = 0; stage == null && attempt < 200; attempt++) {
            pause(0.1);
            try {
                stage = fx(() -> Window.getWindows().stream()
                        .filter(window -> window instanceof Stage && window.isShowing())
                        .map(window -> (Stage) window).findFirst().orElse(null));
            } catch (IllegalStateException notStartedYet) {
                // the toolkit is still coming up
            }
        }
        if (stage == null) {
            throw new IllegalStateException("The box never opened its window");
        }
        fx(() -> {
            scene = stage.getScene();
            stage.setX(60);
            stage.setY(40);
            stage.setAlwaysOnTop(true);
            pointer = new Polygon(0, 0, 0, 17, 4.5, 13, 8, 20, 10.5, 19, 7, 12, 12.5, 12);
            pointer.setFill(Color.web("#1c1c1c"));
            pointer.setStroke(Color.WHITE);
            pointer.setStrokeWidth(1.2);
            pointer.setManaged(false);
            pointer.setMouseTransparent(true);
            pointer.relocate(scene.getWidth() * 0.55, scene.getHeight() * 0.6);
            ((Pane) scene.getRoot()).getChildren().add(pointer);
            return null;
        });
        pause(0.5);
    }

    /** A demo chosen from File, Load demo: the jam is replaced and stops. */
    private void load(String demo) throws Exception {
        fx(() -> {
            MenuBar bar = (MenuBar) scene.lookup(".menu-bar");
            for (MenuItem item : bar.getMenus().getFirst().getItems()) {
                if (item instanceof Menu menu && "Load demo".equals(menu.getText())) {
                    menu.getItems().stream().filter(entry -> demo.equals(entry.getText()))
                            .findFirst().orElseThrow().fire();
                    return null;
                }
            }
            throw new IllegalStateException("No Load demo menu");
        });
        pause(0.3);
    }

    /** Play pressed, and the beats counted from now at {@code bpm}. Silent, the count runs all the same. */
    private void play(double bpm) throws Exception {
        if (sound) {
            click(byId("play-stop"));
        }
        playedNanos = System.nanoTime();
        beatSeconds = 60 / bpm;
    }

    /** Play pressed again, which stops the jam. Silent, there is nothing to stop, and pressing it would start one. */
    private void stop() throws Exception {
        if (sound) {
            click(byId("play-stop"));
        }
    }

    private void untilBeat(double beat) throws InterruptedException {
        long due = playedNanos + Math.round(beat * beatSeconds * 1e9);
        long left = due - System.nanoTime();
        if (left > 0) {
            TimeUnit.NANOSECONDS.sleep(left);
        }
    }

    private static void pause(double seconds) throws InterruptedException {
        TimeUnit.MILLISECONDS.sleep(Math.round(seconds * 1000));
    }

    private Node byId(String id) throws Exception {
        Node found = fx(() -> scene.lookup("#" + id));
        if (found == null) {
            throw new IllegalStateException("Nothing in the window is called " + id);
        }
        return found;
    }

    private Node button(String text) throws Exception {
        return fx(() -> scene.getRoot().lookupAll(".button").stream()
                .filter(node -> node instanceof Button button && text.equals(button.getText()))
                .findFirst().orElseThrow());
    }

    /** A toggle beside the tempo, such as a synth's page, by what is written on it. */
    private Node toggle(String text) throws Exception {
        return fx(() -> scene.getRoot().lookupAll(".toggle-button").stream()
                .filter(node -> node instanceof ToggleButton button && text.equals(button.getText()))
                .findFirst().orElseThrow());
    }

    /** The knob in place {@code index} of the eight, counted along the top row and then the bottom. */
    private Node knob(int index) throws Exception {
        return fx(() -> ((Pane) ((Pane) scene.lookup("#knobs")).getChildren().get(index)).getChildren().getFirst());
    }

    /** A track's chip under the pads, pressed: its part on the screen and its knobs beside it. */
    private void chip(String name) throws Exception {
        Node chip = fx(() -> ((Pane) scene.lookup("#track-chips")).getChildren().stream()
                .filter(node -> node instanceof Button button && name.equals(button.getText()))
                .findFirst().orElseThrow());
        click(chip);
    }

    private void click(Node target) throws Exception {
        glideTo(target, 0.25);
        fx(() -> {
            ((ButtonBase) target).fire();
            return null;
        });
        pause(0.12);
    }

    /** A knob dragged up or down until it has turned {@code turn} of its whole travel. */
    private void turn(Node knob, double turn, double seconds) throws Exception {
        glideTo(knob, 0.2);
        Point2D from = centre(knob);
        // what Knob takes for a full turn; the pointer travels a quarter as far, to stay near it
        double pixels = turn * 180;
        int steps = (int) Math.max(1, Math.round(seconds * FRAME_RATE));
        fx(() -> mouse(knob, MouseEvent.MOUSE_PRESSED, from.getX(), from.getY(), true));
        for (int step = 1; step <= steps; step++) {
            double moved = pixels * ease(step / (double) steps);
            fx(() -> {
                mouse(knob, MouseEvent.MOUSE_DRAGGED, from.getX(), from.getY() - moved, true);
                pointer.relocate(from.getX(), from.getY() - moved / 4);
                return null;
            });
            pause(1 / FRAME_RATE);
        }
        fx(() -> mouse(knob, MouseEvent.MOUSE_RELEASED, from.getX(), from.getY() - pixels, false));
    }

    /** The pad pressed at one corner and dragged to another, both as fractions of its width and height. */
    private void sweep(Node pad, double fromX, double fromY, double toX, double toY, double seconds) throws Exception {
        Bounds bounds = fx(() -> pad.localToScene(pad.getBoundsInLocal()));
        int steps = (int) Math.max(1, Math.round(seconds * FRAME_RATE));
        for (int step = 0; step <= steps; step++) {
            double at = ease(step / (double) steps);
            double x = bounds.getMinX() + bounds.getWidth() * (fromX + (toX - fromX) * at);
            double y = bounds.getMinY() + bounds.getHeight() * (fromY + (toY - fromY) * at);
            EventType<MouseEvent> type = step == 0 ? MouseEvent.MOUSE_PRESSED : MouseEvent.MOUSE_DRAGGED;
            fx(() -> {
                pointer.relocate(x, y);
                return mouse(pad, type, x, y, true);
            });
            pause(1 / FRAME_RATE);
        }
        double x = bounds.getMinX() + bounds.getWidth() * toX;
        double y = bounds.getMinY() + bounds.getHeight() * toY;
        fx(() -> mouse(pad, MouseEvent.MOUSE_RELEASED, x, y, false));
    }

    /** A button held down for {@code seconds}, for the effects that last as long as the press. */
    private void hold(Node target, double seconds) throws Exception {
        Point2D at = centre(target);
        fx(() -> mouse(target, MouseEvent.MOUSE_PRESSED, at.getX(), at.getY(), true));
        pause(seconds);
        fx(() -> mouse(target, MouseEvent.MOUSE_RELEASED, at.getX(), at.getY(), false));
    }

    private void glideTo(Node target, double seconds) throws Exception {
        Point2D to = centre(target);
        Point2D from = fx(() -> new Point2D(pointer.getLayoutX(), pointer.getLayoutY()));
        int steps = (int) Math.max(1, Math.round(seconds * FRAME_RATE));
        for (int step = 1; step <= steps; step++) {
            double at = ease(step / (double) steps);
            fx(() -> {
                pointer.relocate(from.getX() + (to.getX() - from.getX()) * at,
                        from.getY() + (to.getY() - from.getY()) * at);
                pointer.toFront();
                return null;
            });
            pause(1 / FRAME_RATE);
        }
    }

    private Point2D centre(Node node) throws Exception {
        return fx(() -> {
            Bounds bounds = node.localToScene(node.getBoundsInLocal());
            return new Point2D(bounds.getCenterX(), bounds.getCenterY());
        });
    }

    /** Slow at both ends, the way a hand starts and stops. */
    private static double ease(double t) {
        return t * t * (3 - 2 * t);
    }

    private static Void mouse(Node target, EventType<MouseEvent> type, double sceneX, double sceneY, boolean down) {
        target.fireEvent(new MouseEvent(type, sceneX, sceneY, sceneX, sceneY, MouseButton.PRIMARY, 1,
                false, false, false, false, down, false, false, false, false,
                type != MouseEvent.MOUSE_DRAGGED, new PickResult(target, sceneX, sceneY)));
        return null;
    }

    /** Runs {@code work} on the JavaFX thread and waits for what it returns. */
    private static <T> T fx(Callable<T> work) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                done.complete(work.call());
            } catch (Throwable failure) {
                done.completeExceptionally(failure);
            }
        });
        return done.get(10, TimeUnit.SECONDS);
    }

    // ---- the film

    /** Has ffmpeg record the part of the desktop the box covers, each frame stamped with the time of day. */
    private void startFilming(Path film) throws Exception {
        int[] area = fx(() -> {
            double scale = stage.getOutputScaleX();
            // the scene and not the stage: the stage has the title bar and, on Windows, an edge
            // nobody sees that the desktop shows through. Even on both sides, which the encoder
            // insists on
            return new int[] {(int) Math.round((stage.getX() + scene.getX()) * scale),
                    (int) Math.round((stage.getY() + scene.getY()) * scale),
                    (int) (scene.getWidth() * scale) / 2 * 2, (int) (scene.getHeight() * scale) / 2 * 2};
        });
        filming = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "warning",
                "-f", "gdigrab", "-framerate", String.valueOf((int) FRAME_RATE), "-draw_mouse", "0",
                "-use_wallclock_as_timestamps", "1",
                "-offset_x", String.valueOf(area[0]), "-offset_y", String.valueOf(area[1]),
                "-video_size", area[2] + "x" + area[3], "-i", "desktop",
                "-c:v", "libx264", "-preset", "ultrafast", "-crf", "12", "-pix_fmt", "yuv420p",
                "-copyts", film.toString())
                .redirectErrorStream(true)
                .redirectOutput(OUT.resolve("ffmpeg-film-" + name + ".log").toFile())
                .start();
    }

    private void stopFilming() {
        if (filming == null) {
            return;
        }
        try {
            // what ffmpeg takes for "finish the file and go"
            filming.getOutputStream().write('q');
            filming.getOutputStream().flush();
            if (!filming.waitFor(10, TimeUnit.SECONDS)) {
                filming.destroy();
            }
        } catch (IOException | InterruptedException failure) {
            filming.destroy();
        }
    }

    /**
     * A scene's film and tape made into one file. The film's first frame carries the time of day
     * it was taken at and the tape started when its file was made, so the difference, less the
     * time a block takes to be heard, is how far into the tape the film begins. Kept nearly lossless: the scenes are encoded once more when
     * they are joined.
     */
    private static void cut(Path film, Path tape, Path scene) throws Exception {
        Process probe = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries", "format=start_time",
                "-of", "csv=p=0", film.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        double filmStarted = Double.parseDouble(new String(probe.getInputStream().readAllBytes()).trim());
        double tapeStarted = Files.readAttributes(tape, BasicFileAttributes.class).creationTime().toMillis() / 1000.0;
        double into = filmStarted - tapeStarted - HEARD_SECONDS;
        System.out.printf(Locale.ROOT, "%s begins %.3f s into its tape%n", film.getFileName(), into);
        ffmpeg("cut", "-ss", String.format(Locale.ROOT, "%.3f", into), "-i", tape.toString(),
                "-i", film.toString(), "-map", "1:v", "-map", "0:a",
                "-c:v", "libx264", "-preset", "fast", "-crf", "12", "-pix_fmt", "yuv420p",
                "-c:a", "pcm_s16le", "-shortest", scene.toString());
    }

    /** The scenes end to end, encoded for the web: small, and playable before it has all arrived. */
    private static void join(Path demo) throws Exception {
        List<String> arguments = new ArrayList<>();
        StringBuilder inputs = new StringBuilder();
        for (int index = 0; index < SCENES.size(); index++) {
            arguments.addAll(List.of("-i", OUT.resolve("scene-" + SCENES.get(index) + ".mkv").toString()));
            inputs.append('[').append(index).append(":v][").append(index).append(":a]");
        }
        arguments.addAll(List.of("-filter_complex", inputs + "concat=n=" + SCENES.size() + ":v=1:a=1[v][a]",
                "-map", "[v]", "-map", "[a]", "-r", String.valueOf((int) FRAME_RATE),
                "-c:v", "libx264", "-preset", "slow", "-crf", "22", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", demo.toString()));
        ffmpeg("join", arguments.toArray(String[]::new));
        System.out.println("Wrote " + demo.toAbsolutePath());
    }

    private static void ffmpeg(String step, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("ffmpeg", "-y", "-loglevel", "warning"));
        command.addAll(List.of(arguments));
        File log = new File(OUT.toFile(), "ffmpeg-" + step + ".log");
        if (new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start().waitFor() != 0) {
            throw new IllegalStateException("ffmpeg could not " + step + " the film, see " + log);
        }
    }
}
