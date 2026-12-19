package io.groovebox.app;

import io.groovebox.audio.SampleBank;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.transform.Transform;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Takes the large pictures in the README, {@code drums.png}, {@code melody.png} and
 * {@code loop.png}, at twice the size of the screen. Like a film take, the box opens in an
 * invisible window with its sound going to {@link SilentOutput}, and nothing presses Play, so the
 * pictures are always of a box at rest and nothing is heard.
 *
 * <p>The loop is a drum loop made here rather than a file from disk, so that the picture of the
 * slices comes out the same on any machine.
 */
public final class ReadmeShots {

    private final Path out;
    private final Queue<Shot> shots = new ArrayDeque<>();
    private Stage stage;
    private Box box;

    /** One picture: what to do to the box first, and the file it goes into. */
    private record Shot(String name, Step step) { }

    @FunctionalInterface
    private interface Step {
        void run() throws Exception;
    }

    private ReadmeShots(Path out) {
        this.out = out;
    }

    public static void main(String[] args) throws Exception {
        var shots = new ReadmeShots(Path.of(args.length > 0 ? args[0] : "build/shots"));
        Files.createDirectories(shots.out);
        SilentOutput.select();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> fail(failure));
        Platform.startup(() -> {
            try {
                shots.open();
            } catch (Throwable failure) {
                fail(failure);
            }
        });
    }

    private void open() throws Exception {
        stage = new Stage();
        stage.setOpacity(0);
        box = new Box(SampleBank.load(Path.of("samples"), 44100), null, null, () -> { });
        box.open(null);
        box.show(stage);
        // the Disco jam with the kick picked, its four on the floor lit on the pads
        shots.add(new Shot("drums", () -> {
            load("Disco");
            chip("drums");
        }));
        // the Da Funk 303 on its filter page: the ladder, the diode drive and the accent
        shots.add(new Shot("melody", () -> {
            load("Da Funk");
            chip("303");
            click("synth-page-filter");
        }));
        // the Disco jam with a drum loop added, cut into eighths on the pads
        shots.add(new Shot("loop", () -> {
            load("Disco");
            box.addLoop(drumLoop());
        }));
        next();
    }

    /** Lets the box draw what the last step changed before it is pictured. */
    private void next() {
        Shot shot = shots.poll();
        if (shot == null) {
            box.close();
            stage.hide();
            Platform.exit();
            return;
        }
        try {
            shot.step().run();
        } catch (Exception failure) {
            fail(failure);
        }
        var settle = new PauseTransition(Duration.millis(800));
        settle.setOnFinished(event -> {
            try {
                save(shot.name());
                next();
            } catch (Exception failure) {
                fail(failure);
            }
        });
        settle.play();
    }

    private void save(String name) throws Exception {
        // an error the box shows goes into a window of its own, which the picture would leave out
        for (var window : Window.getWindows()) {
            if (window != stage && window.isShowing() && window.getScene() != null) {
                var texts = window.getScene().getRoot().lookupAll(".label").stream()
                        .map(node -> ((Label) node).getText()).toList();
                throw new IllegalStateException("the box showed a window before " + name + ": " + texts);
            }
        }
        var root = stage.getScene().getRoot();
        renew(root);
        root.applyCss();
        root.layout();
        var params = new SnapshotParameters();
        params.setTransform(Transform.scale(2, 2));
        params.setFill(stage.getScene().getFill());
        WritableImage image = root.snapshot(params, null);
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        picture.setRGB(0, 0, width, height, pixels, 0, width);
        ImageIO.write(picture, "png", out.resolve(name + ".png").toFile());
        System.out.printf("%s: %d x %d%n", name, width, height);
    }

    /**
     * Lays out again what a scroll pane holds and drops its cached picture. Without a window on
     * screen no pulse does that, so a track bar that changed would be pictured as it was before.
     */
    private static void renew(Node node) {
        node.setCache(false);
        if (node instanceof ScrollPane pane && pane.getContent() instanceof Parent content) {
            content.applyCss();
            content.requestLayout();
            content.layout();
            content.autosize();
            pane.requestLayout();
        }
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(ReadmeShots::renew);
        }
    }

    /** Two bars of kick, snare and hats at 120 BPM, written to a WAV file for the box to slice. */
    private Path drumLoop() throws Exception {
        int rate = 44100;
        int frames = rate * 4;
        byte[] pcm = new byte[frames * 2];
        var noise = new java.util.Random(7);
        for (int i = 0; i < frames; i++) {
            double t = i / (double) rate;
            double kick = t % .5;
            double hat = t % .25;
            double snare = (t + .5) % 1;
            double v = .7 * Math.sin(2 * Math.PI * (48 * kick + 2 * (1 - Math.exp(-35 * kick)))) * Math.exp(-14 * kick)
                    + .12 * (noise.nextDouble() * 2 - 1) * Math.exp(-100 * hat)
                    + .3 * (noise.nextDouble() * 2 - 1) * Math.exp(-22 * snare);
            short sample = (short) (Math.max(-1, Math.min(1, v)) * 30000);
            pcm[i * 2] = (byte) sample;
            pcm[i * 2 + 1] = (byte) (sample >> 8);
        }
        Path file = out.resolve("Drum loop.wav").toAbsolutePath();
        var format = new AudioFormat(rate, 16, 1, true, false);
        try (var input = new AudioInputStream(new ByteArrayInputStream(pcm), format, frames)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, file.toFile());
        }
        return file;
    }

    private void chip(String label) throws Exception {
        for (var node : ((HBox) field(box, "chips")).getChildren()) {
            if (node instanceof Button button && button.getText().equals(label)) {
                button.fire();
                return;
            }
        }
        throw new IllegalStateException("no track chip " + label);
    }

    private void load(String title) {
        var file = ((MenuBar) stage.getScene().lookup(".menu-bar")).getMenus().getFirst();
        var demos = (Menu) file.getItems().stream().filter(m -> "Load demo".equals(m.getText())).findFirst().orElseThrow();
        demos.getItems().stream().filter(m -> m.getText().startsWith(title)).findFirst().orElseThrow().fire();
    }

    private void click(String id) {
        var button = (ButtonBase) stage.getScene().lookup("#" + id);
        if (button == null) {
            throw new IllegalStateException("nothing on screen is #" + id);
        }
        button.fire();
    }

    /** Reads a private field, since the shots drive the box from outside. */
    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void fail(Throwable failure) {
        failure.printStackTrace();
        System.exit(1);
    }
}
