package io.groovebox.session;

import io.groovebox.model.Drum;
import io.groovebox.model.Scale;
import io.groovebox.model.Voice;
import io.groovebox.synth.WahSynth;
import io.groovebox.synth.SynthRouting;
import io.groovebox.synth.SynthSetting;
import io.groovebox.synth.FilterKind;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DaFunkJamTest {
    @Test
    void themeAndLayeredKicksSurviveSaving(@TempDir Path directory) throws Exception {
        var session = new Session();
        DaFunkJam.startIn(session);
        var file = directory.resolve("funk.yml");
        session.save(file);
        var loaded = new Session();
        loaded.open(file);
        for (Session jam : new Session[]{session, loaded}) {
            assertEquals(110, jam.bpm());
            assertEquals(16, jam.loopBeats());
            assertEquals(new Scale(7, Scale.Mode.MINOR), jam.scale());
            assertEquals(4, jam.rows().size());
            assertEquals(Drum.KICK, jam.rows().getFirst().drum());
            assertEquals(Drum.FAT_KICK, jam.rows().get(1).drum());
            assertEquals(0, jam.rows().get(1).envelope().semitones());
            assertTrue(jam.rows().get(3).accents()[15] > 0);
            var lead = (StudioTrack.Melody) jam.tracks().get(1);
            assertTrue(lead.instrument().playable());
            assertEquals("funk", lead.instrument().patch());
            var sound = lead.instrument().setting();
            assertEquals(100f, sound.params().cutoffHz());
            assertEquals(2330f, sound.params().filterEnvAmountHz());
            assertEquals(.82f, sound.params().sustainLevel());
            assertEquals(1.442f, sound.params().releaseSeconds());
            assertEquals(.57f, sound.effects().delayFeedback());
            assertEquals(0f, sound.effects().delayMix());
            assertEquals(.12f, sound.effects().reverbMix());
            assertEquals(.38f, sound.effects().duckDepth());
            assertEquals(12027, lead.instrument().synth().render(67, 12027, 44100).frameCount());
            var notes = jam.notesOf(lead.source(), jam.loopBeats());
            assertEquals(15, notes.size());
            assertEquals(new Voice.Pitch(67), notes.getFirst().voice());
            assertEquals(3.5, notes.get(4).beat());
            assertEquals(16, notes.getLast().beat() + notes.getLast().durationBeats());

            var acid = (StudioTrack.Melody) jam.tracks().get(2);
            assertEquals("303", acid.name());
            assertEquals(1.6f, acid.gain());
            assertEquals(.5f, jam.tracks().get(1).gain(), "the wah under the 303");
            assertEquals("acid", acid.instrument().patch());
            var acidSound = acid.instrument().setting().params();
            assertEquals(5, acidSound.unisonVoices());
            assertEquals(14.5f, acidSound.detuneCents());
            assertEquals(0f, acidSound.subLevel());
            assertEquals(FilterKind.LADDER, acidSound.filter());
            assertEquals(5050f, acidSound.cutoffHz());
            assertEquals(.36f, acidSound.resonance());
            assertEquals(4000f, acidSound.filterEnvAmountHz());
            assertEquals(.15f, acidSound.filterDecaySeconds());
            assertEquals(.55f, acidSound.sustainLevel());
            assertEquals(.08f, acidSound.releaseSeconds());
            assertEquals(2f, acidSound.drive());
            var acidEffects = acid.instrument().setting().effects();
            assertEquals(.18f, acidEffects.crush());
            assertEquals(.1f, acidEffects.reverbMix());
            assertEquals(0f, acidEffects.delayMix());
            assertEquals(0f, acidEffects.duckDepth());
            var line = jam.notesOf(acid.source(), jam.loopBeats());
            assertEquals(64, line.size());
            // the bar as the TD-3 sheet has it, two octaves under middle C
            int[] pitches = {31, 58, 43, 53, 39, 36, 24, 48, 51, 27, 53, 55, 34, 31, 24, 43};
            String accents = "....AAAA...A....", slides = "..S.S.S.S.SS.SSS";
            for (int i = 0; i < line.size(); i++) {
                var note = line.get(i);
                int step = i % 16;
                assertEquals(i * .25, note.beat());
                assertEquals(new Voice.Pitch(pitches[step]), note.voice());
                assertEquals(accents.charAt(step) == 'A' ? 1f : .7f, note.velocity());
                assertEquals(slides.charAt(step) == 'S', note.slide());
                assertEquals(note.slide() ? .25 : .125, note.durationBeats());
            }
        }
    }

    @Test
    void referenceKeepsTheEditedPatchAcrossCopySaveAndLoad(@TempDir Path directory) throws Exception {
        var jam = new Session();
        DaFunkJam.startIn(jam);
        var lead = jam.tracks().firstMelody().instrument();
        var now = lead.setting();
        var path = now.params().routing().withInterval(-12).withLevel(.3f).withGate(.75f);
        var changed = now.params().withRouting(path).withCutoff(321).withVoices(2).withDrive(.5f);
        lead.set(new SynthSetting(now.preset(), changed, now.effects(), now.delaySync()));
        lead.auditionWah(true);
        var file = directory.resolve("compare.yml");
        jam.save(file);
        jam.open(file);
        for (var copy : new Instrument[]{lead.copy(), jam.tracks().firstMelody().instrument()}) {
            assertTrue(copy.auditioningWah());
            assertArrayEquals(new WahSynth().render(67, 2000, 44100).copyMono(),
                    copy.synth().render(67, 2000, 44100).copyMono());
            copy.auditionWah(false);
            assertEquals(path, copy.setting().params().routing());
            assertEquals(changed, copy.setting().params());
            assertEquals(FilterKind.BAND_PASS, changed.filter());
            copy.auditionWah(true);
            assertTrue(copy.load("pluck"));
            assertFalse(copy.auditioningWah());
            assertEquals(SynthRouting.DEFAULT, copy.setting().params().routing());
        }
    }

    @Test
    void theAccentAndGlideAreSavedAndSessionsFromBeforeThemPlayAsTheyDid(@TempDir Path directory) throws Exception {
        var jam = new Session();
        DaFunkJam.startIn(jam);
        var acid = ((StudioTrack.Melody) jam.tracks().get(2)).instrument();
        var now = acid.setting();
        acid.set(new SynthSetting(now.preset(), now.params().withRouting(now.params().routing().withAccent(.6f).withGlide(.25f)),
                now.effects(), now.delaySync()));
        var file = directory.resolve("accent.properties");
        jam.save(file);
        jam.open(file);
        var saved = ((StudioTrack.Melody) jam.tracks().get(2)).instrument().setting().params().routing();
        assertEquals(.6f, saved.accent());
        assertEquals(.25f, saved.glideSeconds());

        Files.write(file, Files.readAllLines(file).stream()
                .filter(line -> !line.contains("routing.accent") && !line.contains("routing.glideSeconds")).toList());
        jam.open(file);
        var older = ((StudioTrack.Melody) jam.tracks().get(2)).instrument().setting().params();
        assertEquals(0f, older.routing().accent());
        assertEquals(SynthRouting.GLIDE_SECONDS, older.routing().glideSeconds());
        assertEquals(now.params(), older);
    }

    @Test
    void previousSessionsKeepTheOriginalSignalPath(@TempDir Path directory) throws Exception {
        var jam = new Session();
        DemoJam.startIn(jam);
        var sound = jam.tracks().firstMelody().instrument().setting();
        var file = directory.resolve("older.properties");
        jam.save(file);
        Files.write(file, Files.readAllLines(file).stream().filter(line -> !line.contains(".routing.")).toList());
        jam.open(file);
        assertEquals(sound, jam.tracks().firstMelody().instrument().setting());
    }

    @Test
    void shortAndLongNotesFadeToSilenceBeforeTheNextAttack() {
        var synth = new WahSynth();
        for (int held : new int[]{12027, 60136}) {
            var voice = synth.voice(67, held, 44100);
            int length = held;
            double peak = 0;
            for (int i = 0; i < length; i++) {
                assertFalse(voice.finished());
                float sample = voice.next();
                if (i == length - 1) assertEquals(0, sample, 1e-6);
                assertTrue(Math.abs(sample) < .16);
                peak = Math.max(peak, Math.abs(sample));
            }
            assertTrue(voice.finished());
            assertTrue(peak > .1);
            assertEquals(length, synth.render(67, held, 44100).frameCount());
        }
    }
}
