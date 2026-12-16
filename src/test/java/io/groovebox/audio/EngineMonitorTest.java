package io.groovebox.audio;

import io.groovebox.session.DemoJam;
import io.groovebox.session.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class EngineMonitorTest {
    @Test
    void theLiveRendererPublishesVoicesAndRemembersRecentPcm(@TempDir Path empty) throws Exception {
        var session = new Session();
        DemoJam.startIn(session);
        var engine = new AudioEngine(SampleBank.load(empty, AudioEngine.DEFAULT_SAMPLE_RATE));
        var renderer = engine.liveRenderer(session::jam, false);
        var limiter = new Limiter(AudioEngine.DEFAULT_SAMPLE_RATE, 2);
        int kit = session.rows().size();
        var monitor = new EngineMonitor(0, kit, kit + 1, kit + 2, kit + 3);
        var mix = new float[1024];
        var pcm = new byte[2048];
        renderer.renderNext(mix);
        limiter.process(mix, 512);
        AudioEngine.encodePcm16(mix, 512, pcm);
        var bytes = pcm.clone();
        renderer.publishBlock(monitor, pcm, limiter);
        var block = monitor.latest();
        assertTrue(block.activeVoices() > 0);
        assertTrue(peak(block.track(0)) > .01);
        assertTrue(peak(block.track(2)) > 0);
        assertEquals(limiter.gain(), block.limiterGain());
        assertArrayEquals(bytes, pcm);
        assertTrue(peak(block.recent()) > .01);
        var first = Arrays.copyOf(block.recent(), EngineMonitor.BINS);
        Arrays.fill(pcm, (byte) 0);
        renderer.publishBlock(monitor, pcm, limiter);
        block = monitor.latest();
        assertEquals(0, block.recent()[0]);
        assertArrayEquals(first, Arrays.copyOfRange(block.recent(), EngineMonitor.BINS, 2 * EngineMonitor.BINS));
    }

    private static float peak(float[] samples) {
        float peak = 0;
        for (float sample : samples) peak = Math.max(peak, Math.abs(sample));
        return peak;
    }

    @Test
    void aLaneSumsItsDrumRowsAndTheOutputReadsBothPcmChannels() {
        var meters = new LevelMeters(512);
        meters.begin(4);
        meters.add(0, 0, 1, 1);
        meters.add(1, 0, .4f, .4f);
        meters.add(2, 0, -.1f, -.1f);
        meters.add(3, 0, .6f, .6f);
        // The first track is on the previous page. The next two are rows of the kit.
        var monitor = new EngineMonitor(1, 3, 4);
        assertNull(monitor.latest());
        var pcm = new byte[2048];
        pcm[1] = 64;
        pcm[3] = -32;
        monitor.accept(meters, pcm, 7, .8f);
        var block = monitor.latest();
        assertNotNull(block);
        assertEquals(.3f, block.track(0)[0], .0001f);
        assertEquals(.6f, block.track(1)[0]);
        assertEquals(.5f, block.left()[0], .0001f);
        assertEquals(-.25f, block.right()[0], .0001f);
        assertEquals(7, block.activeVoices());
        assertEquals(.8f, block.limiterGain());
    }

    @Test
    void aBusyDisplayKeepsItsBlockAndSkipsStraightToTheLatestOne() {
        var monitor = new EngineMonitor(0, 1);
        var meters = new LevelMeters(512);
        meters.begin(1);
        var pcm = new byte[2048];
        monitor.accept(meters, pcm, 1, 1);
        var held = monitor.latest();
        assertNotNull(held);
        for (int i = 2; i <= 30; i++) {
            Arrays.fill(pcm, (byte) i);
            monitor.accept(meters, pcm, i, 1);
        }
        assertEquals(1, held.activeVoices());
        assertEquals(0, held.left()[0]);
        assertEquals(30, monitor.latest().activeVoices());
    }
}
