package io.groovebox.app;

import com.sun.javafx.application.ParametersImpl;
import io.groovebox.audio.AudioEngine;
import io.groovebox.audio.FilmTape;
import io.groovebox.audio.SampleBank;
import io.groovebox.audio.WavTape;
import io.groovebox.controls.PanelKnob;
import io.groovebox.session.DaFunkJam;
import io.groovebox.session.Playback;
import io.groovebox.session.Session;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.Slider;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * Records one take of the README film: the box in an invisible window playing a demo while a
 * script turns its knobs, every frame piped to ffmpeg and every sample written to a WAV file.
 * The sound goes through {@link SilentOutput}, so a take never plays out loud.
 *
 * <p>{@code LeadJam} is the Disco part: the pad alone, then the pad and the lead together while
 * the lead goes from one voice to five and its filter sweeps in two bars, then the whole band
 * for two bars in the mixer, then into the master filter. {@code Return} is the Da Funk part:
 * the 303, the mixer, the talkbox, the scatter and the engine view. The script is keyed to seconds into the take, and
 * {@code src/film/cut/demo.ffscript} cuts and captions the takes by those same seconds.
 */
public final class FilmTake {
    private static final int FPS = 30;

    private final String name;
    private final Path out;
    private Stage stage;
    private Groovebox app;
    private WavTape sound;
    private Box box;
    private Session session;
    private AudioEngine.LiveSession live;
    private double duration;
    private int step;

    private FilmTake(String name, Path out) {
        this.name = name;
        this.out = out;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || !List.of("LeadJam", "Return").contains(args[0])) {
            throw new IllegalArgumentException("usage: FilmTake LeadJam|Return [folder]");
        }
        var take = new FilmTake(args[0], Path.of(args.length > 1 ? args[1] : "build/takes"));
        Files.createDirectories(take.out);
        SilentOutput.select();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> fail(failure));
        // a take that hangs would otherwise keep an invisible window open for good
        Thread.ofPlatform().daemon().start(() -> {
            try {
                Thread.sleep(110_000);
            } catch (InterruptedException ignored) {
                return;
            }
            System.err.println("the take ran out of time");
            System.exit(9);
        });
        Platform.startup(() -> {
            try {
                take.app = new Groovebox();
                ParametersImpl.registerParameters(take.app, new ParametersImpl(List.of()));
                take.stage = new Stage();
                take.stage.setOpacity(0);
                take.app.start(take.stage);
                var settle = new PauseTransition(Duration.millis(900));
                settle.setOnFinished(e -> take.record());
                settle.play();
            } catch (Throwable failure) {
                fail(failure);
            }
        });
    }

    private void record() {
        try {
            int width = (int) stage.getScene().getWidth();
            int height = (int) stage.getScene().getHeight();
            Process ffmpeg = new ProcessBuilder("ffmpeg", "-v", "error", "-f", "rawvideo", "-pix_fmt", "bgra",
                    "-s", width + "x" + height, "-r", String.valueOf(FPS), "-i", "pipe:0",
                    "-c:v", "libx264", "-preset", "ultrafast", "-crf", "8", "-pix_fmt", "yuv444p", "-threads", "3",
                    "-y", out.resolve(name + ".mkv").toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            var pipe = ffmpeg.getOutputStream();
            var frame = new WritableImage(width, height);
            var bytes = new byte[width * height * 4];
            setUp();
            new AnimationTimer() {
                int frames;

                @Override
                public void handle(long now) {
                    try {
                        // the clock is the audio the line has taken, so picture and sound agree
                        double t = live.playedSeconds();
                        if (live.failure().isPresent()) {
                            throw new IllegalStateException("playback failed", live.failure().get());
                        }
                        if (t >= duration) {
                            stop();
                            box.close();
                            sound.close();
                            app.stop();
                            stage.hide();
                            pipe.close();
                            ffmpeg.waitFor();
                            System.out.printf("%s: %d frames, %.2f s%n", name, frames, t);
                            Platform.exit();
                            return;
                        }
                        if (t * FPS < frames) {
                            return;
                        }
                        act(t);
                        stage.getScene().getRoot().snapshot(null, frame);
                        frame.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getByteBgraInstance(),
                                bytes, 0, width * 4);
                        // a late pulse repeats the frame rather than letting the film run short
                        while (frames <= t * FPS) {
                            pipe.write(bytes);
                            frames++;
                        }
                    } catch (Throwable failure) {
                        fail(failure);
                    }
                }
            }.start();
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private void setUp() throws Exception {
        sound = FilmTape.open(out.resolve(name + ".wav"), 44100, 2);
        box = new Box(SampleBank.load(Path.of("samples"), 44100), sound, null, () -> { });
        session = (Session) field(box, "session");
        box.open(null);
        box.show(stage);
        if (name.equals("LeadJam")) {
            load("Disco");
            duration = 33;
            chip("lead");
            click("synth-page-osc");
            turn(1, 1);
            turn(2, 17);
            chip("pad");
            click("synth-page-filter");
            click("view-mixer");
            click("mixer-solo-2");
        } else {
            daFunkJam();
            duration = 36;
            chip("wah");
            click("synth-page-osc");
        }
        click("play-stop");
        live = ((Playback) field(box, "playback")).live();
    }

    private void act(double t) throws Exception {
        if (name.equals("LeadJam")) {
            disco(t);
        } else {
            daFunk(t * 110 / 60);
        }
    }

    /** The Disco part, by seconds at 120 BPM: two to a bar. */
    private void disco(double t) throws Exception {
        var cutoff = (PanelKnob) field(box, "cutoff");
        if (step == 0 && t >= 1.94) {
            click("view-instrument");
            step++;
        }
        if (step == 1) {
            cutoff.setValue(curve(t, 2, 210, 3.8, 4860, 5.88, 1506));
        }
        if (step == 1 && t >= 5.93) {
            // the lead joins the pad alone, so its voices and its filter are what is heard
            chip("lead");
            click("synth-page-osc");
            click("view-mixer");
            click("mixer-solo-1");
            step++;
        }
        if (step == 2 && t >= 7.96) {
            click("view-instrument");
            step++;
        }
        if (step == 3) {
            turn(1, curve(t, 8.48, 1, 10.43, 5));
            if (t >= 11.96) {
                click("synth-page-filter");
                step++;
            }
        }
        if (step == 4) {
            // two bars up and no way back: the band lands on the lead with its filter open, so
            // the drop is a lift and not the moment the lead goes dark
            cutoff.setValue(829.8 * Math.pow(7, curve(t, 12, 0, 15.9, 1)));
            if (t >= 15.94) {
                // the whole band comes back for two bars, in the mixer, so the drums and the
                // bass are heard before the master filter takes them
                click("view-mixer");
                click("mixer-solo-1");
                click("mixer-solo-2");
                step++;
            }
        }
        if (step == 5 && t >= 19.94) {
            click("view-effects");
            step++;
        }
        if (step == 6) {
            // two bars of high-pass, thinning the band out of its bass, then back through the
            // middle and three bars down into the low-pass while the dub builds
            double x = curve(t, 20, .5, 20.4, .52, 22.6, .8, 23.6, .8, 24.3, .5, 24.6, .48,
                    27.6, .2, 28, .2, 30, .046);
            double y = curve(t, 20, 0, 21, .02, 24, .06, 27.8, .16, 29.9, .215);
            ((FxPad) field(box, "fxPad")).perform(x, y);
            if (t >= 29.89) {
                session.setMasterGain(0);
                step++;
            }
        }
    }

    /** The Da Funk part, by beats at 110 BPM. */
    private void daFunk(double b) throws Exception {
        if (step == 0 && b >= 6.93) {
            chip("303");
            click("view-mixer");
            step++;
        }
        if (step == 1 && b >= 7.88) {
            click("mixer-solo-2");
            step++;
        }
        if (step == 2 && b >= 10) {
            click("view-instrument");
            click("synth-page-filter");
            step++;
        }
        if (step == 3) {
            turn(0, curve(b, 10, 5050, 12.26, 380, 13.7, 280, 17.62, 3420));
            turn(1, curve(b, 10, .36, 11.26, .36, 13.52, .83, 15.7, .81, 17.86, .36));
            turn(7, curve(b, 10, 2, 11.54, .56, 13.62, .56, 15.91, 2));
        }
        if (step == 3 && b >= 18.94) {
            click("view-mixer");
            click("mixer-mute-1");
            step++;
        }
        if (step == 4 && b >= 19.89) {
            click("mixer-solo-2");
            step++;
        }
        if (step == 5 && b >= 23.89) {
            click("mixer-mute-1");
            step++;
        }
        // the moves from here on are written two bars early: the 303 and the mixer keep the
        // screen for eight more beats before the talkbox
        b -= 8;
        if (step == 6 && b >= 23.91) {
            click("view-effects");
            click("fx-lock-talkbox");
            step++;
        }
        if (step == 7) {
            ((Slider) stage.getScene().lookup("#fx-slider-talkbox"))
                    .setValue(curve(b, 24, 0, 25.89, .44, 26.8, .36, 28.31, .86, 29.52, .6, 30.23, .65, 31.89, 0));
            if (b >= 31.91) {
                click("release-fx");
                scatter();
                step++;
            }
        }
        if (step == 8) {
            double x = curve(b - 32, 0, .5, 2.4, .48, 6.86, .305, 8.05, .32, 11.85, .5);
            double y = curve(b - 32, 0, 0, 3, .016, 7, .105, 11.8, 0, 14.9, .09);
            ((FxPad) field(box, "fxPad")).perform(x, y);
        }
        if (step == 8 && b >= 43.91) {
            click("release-fx");
            click("view-engine");
            step++;
        }
        if (step == 9 && b >= 48) {
            click("engine-java");
            step++;
        }
        if (step == 10 && b >= 52) {
            click("engine-java");
            click("engine-pcm");
            step++;
        }
    }

    /** Scatter on quarters, held by its lock, as a hand would leave it. */
    private void scatter() throws Exception {
        var knob = stage.getScene().lookup("#fx-scatter-step");
        var set = knob.getClass().getDeclaredMethod("setValue", double.class);
        set.setAccessible(true);
        set.invoke(knob, 1.0);
        ((Strip) field(box, "scatter")).perform(2);
        click("fx-lock-scatter");
    }

    /**
     * A knob move through the given (time, value) points, eased in and out between each pair,
     * so a turn starts and lands the way a hand does.
     */
    private static double curve(double t, double... points) {
        for (int i = 2; i < points.length; i += 2) {
            if (t < points[i]) {
                double f = Math.clamp((t - points[i - 2]) / (points[i] - points[i - 2]), 0, 1);
                return points[i - 1] + (points[i + 1] - points[i - 1]) * f * f * (3 - 2 * f);
            }
        }
        return points[points.length - 1];
    }

    private void turn(int index, double value) throws Exception {
        var cell = (VBox) ((GridPane) field(box, "knobs")).getChildren().get(index);
        var dial = cell.getChildren().getFirst();
        var set = dial.getClass().getDeclaredMethod("setValue", double.class);
        set.setAccessible(true);
        set.invoke(dial, value);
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

    /**
     * Da Funk is not under Load demo, so the take starts it as that menu starts a jam, then puts
     * in the kit from {@code samples/da-funk} the film was recorded with, when it is there.
     */
    private void daFunkJam() throws Exception {
        var replace = Box.class.getDeclaredMethod("replaceJam", Runnable.class);
        replace.setAccessible(true);
        replace.invoke(box, (Runnable) () -> DaFunkJam.startIn(session));
        Path folder = Path.of("samples", "da-funk").toAbsolutePath();
        if (Files.isDirectory(folder)) {
            ((Playback) field(box, "playback")).useDrumKit(SampleBank.loadKit(folder, AudioEngine.DEFAULT_SAMPLE_RATE));
            session.setDrumSamplesFolder(folder);
        }
    }

    private void click(String id) {
        var button = (ButtonBase) stage.getScene().lookup("#" + id);
        if (button == null) {
            throw new IllegalStateException("nothing on screen is #" + id);
        }
        button.fire();
    }

    /** Reads a private field, walking up the class tree, since the take drives the box from outside. */
    private static Object field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException ignored) {
                // try the superclass
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static void fail(Throwable failure) {
        failure.printStackTrace();
        System.exit(1);
    }
}
