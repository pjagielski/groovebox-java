package io.groovebox.audio;

import io.groovebox.model.Drum;
import io.groovebox.model.MelodyTrack;
import io.groovebox.model.Note;
import io.groovebox.model.Song;
import io.groovebox.synth.PitchSynth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Fills heard as the live renderer plays them: a click on some beats, repeated by a fill. */
class FillsTest {
    private static final int RATE = 44_100;
    private static final int BLOCK = 512;
    // at 120 BPM
    private static final int BEAT = 22_050;
    private static final PitchSynth NONE = (note, frames, rate) -> {
        throw new IllegalStateException("drums only");
    };

    @Test
    void aStutterRepeatsTheFirstSliceOfItsBeatAndLetsTheNextLoopBegin() {
        // the click on beat 3 four times to the beat, and beats 0 of the next loops as they are
        for (int pass = 0; pass < 2; pass++) {
            assertEquals(List.of(0.0, 3.0, 3.25, 3.5, 3.75), beats(Fill.Kind.STUTTER, 4, 3, 1).get(pass));
        }
    }

    @Test
    void aBeatRepeatStrikesTheNotesOfItsFirstSliceAgain() {
        for (int pass = 0; pass < 2; pass++) {
            assertEquals(List.of(0.0, 3.0, 3.5), beats(Fill.Kind.BEAT_REPEAT, 2, 3, 1).get(pass));
        }
    }

    @Test
    void aStutterHasNothingInItOfWhatWasJustBeforeItsBeat() {
        Fills fills = new Fills();
        fills.set(List.of(new Fill(Fill.Kind.STUTTER, 4, 3, 1, 4)));
        // the hit before is in the same block of the engine's as the slice's first frame
        var renderer = renderer(new AtomicReference<>(jam(fills, 0, 2.98, 3)));
        assertEquals(List.of(0.0, 2.98, 3.0, 3.25, 3.5, 3.75), clicks(render(renderer, 4)));
    }

    @Test
    void aBeatRepeatOfSilenceIsOverBeforeTheNextLoopsFirstBeat() {
        // beat 1 has no hit, so nothing repeats, and beat 3 is not heard
        assertEquals(List.of(List.of(0.0), List.of(0.0)), beats(Fill.Kind.BEAT_REPEAT, 1, 1, 3));
    }

    @Test
    void aFillOverTheWholeLoopStillBeginsWithEachOne() {
        List<Double> everyBeat = List.of(0.0, 1.0, 2.0, 3.0);
        for (Fill.Kind kind : Fill.Kind.values()) {
            assertEquals(List.of(everyBeat, everyBeat), beats(kind, 1, 0, 9), kind + "");
        }
    }

    @Test
    void aFillThatIsNoFillIsNotTakenToTheAudioThread() {
        assertThrows(IllegalArgumentException.class, () -> new Fill(Fill.Kind.STUTTER, 0.5, 0, 1, 4));
        assertThrows(IllegalArgumentException.class, () -> new Fill(Fill.Kind.BEAT_REPEAT, Double.NaN, 0, 1, 4));
        assertThrows(IllegalStateException.class, () -> Fills.NONE.set(List.of()));
    }

    @Test
    void aFillChangedWhileTheLoopPlaysIsHeardInItAndANewJamsWaitsForItsOwn() {
        Fills fills = new Fills();
        AtomicReference<AudioEngine.Jam> jam = new AtomicReference<>(jam(fills));
        var renderer = renderer(jam);
        render(renderer, 1);
        fills.set(List.of(new Fill(Fill.Kind.STUTTER, 2, 3, 1, 4)));
        Fills later = new Fills();
        later.set(List.of(new Fill(Fill.Kind.STUTTER, 4, 0, 1, 4)));
        jam.set(jam(later));
        // the loop under way still has the first jam's
        List<Double> heard = clicks(render(renderer, 5));
        assertEquals(List.of(2.0, 2.5, 3.0, 3.25, 3.5, 3.75), heard);
    }

    @Test
    void aJamTakenNowBringsItsFillsIntoTheLoopUnderWay() {
        AtomicReference<AudioEngine.Jam> jam = new AtomicReference<>(jam(new Fills()));
        var renderer = renderer(jam);
        render(renderer, 1);
        Fills taken = new Fills();
        taken.set(List.of(new Fill(Fill.Kind.STUTTER, 2, 3, 1, 4)));
        jam.set(jam(taken));
        renderer.takeNow();
        assertEquals(List.of(2.0, 2.5), clicks(render(renderer, 2 + 1)).subList(0, 2));
    }

    // the beats of each of two loops that a click is heard on
    private static List<List<Double>> beats(Fill.Kind kind, double times, double at, double length) {
        Fills fills = new Fills();
        fills.set(List.of(new Fill(kind, times, at, length, 4)));
        var renderer = renderer(new AtomicReference<>(jam(fills)));
        List<Double> heard = clicks(render(renderer, 8));
        return List.of(heard.stream().filter(beat -> beat < 4).toList(),
                heard.stream().filter(beat -> beat >= 4).map(beat -> beat - 4).toList());
    }

    private static AudioEngine.Jam jam(Fills fills) {
        return jam(fills, 0, 3);
    }

    private static AudioEngine.Jam jam(Fills fills, double... hits) {
        var notes = java.util.Arrays.stream(hits).mapToObj(beat -> new Note(beat, Drum.KICK, 0.25, 1)).toList();
        var drums = new MelodyTrack(notes, 4, 1);
        return new AudioEngine.Jam(new Song(120, 4, List.of(drums)), List.of(NONE), List.of(AudioEngine.Jam.HERE), 1, fills);
    }

    private static AudioEngine.LiveRenderer renderer(AtomicReference<AudioEngine.Jam> jam) {
        float[] click = new float[100];
        java.util.Arrays.fill(click, 0.5f);
        var engine = new AudioEngine(SampleBank.from(Map.of(Drum.KICK, Sample.mono(click))), RATE, BLOCK, 16);
        return engine.liveRenderer(jam::get, false);
    }

    // the frames rendered so far are the blocks of the calls before
    private static float[] render(AudioEngine.LiveRenderer renderer, int beats) {
        int blocks = beats * BEAT / BLOCK;
        float[] left = new float[blocks * BLOCK];
        float[] mix = new float[2 * BLOCK];
        for (int block = 0; block < blocks; block++) {
            renderer.renderNext(mix);
            for (int frame = 0; frame < BLOCK; frame++) left[block * BLOCK + frame] = mix[2 * frame];
        }
        return left;
    }

    // where the sound comes out of silence, to a hundredth of a beat
    private static List<Double> clicks(float[] left) {
        List<Double> found = new java.util.ArrayList<>();
        int silent = 1_000;
        for (int frame = 0; frame < left.length; frame++) {
            if (Math.abs(left[frame]) > 0.05) {
                if (silent > 150) found.add(Math.round(100.0 * frame / BEAT) / 100.0);
                silent = 0;
            } else {
                silent++;
            }
        }
        return found;
    }
}
