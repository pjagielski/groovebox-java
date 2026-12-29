package io.groovebox.live.engine

import io.groovebox.live.LiveJam
import io.groovebox.live.LiveTrack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FakeLiveEngineTest {
    @Test
    fun theEnginePageSeesTheNewestJamsTracksAndMutesThem() {
        val engine = FakeLiveEngine()
        val before = engine.engineSource.revision()
        engine.publish(LiveJam(100.0, 8.0, listOf(LiveTrack("drums", emptyList()), LiveTrack("bass", emptyList()))))

        val source = engine.engineSource
        assertNotSame(before, source.revision())
        assertEquals(2, source.lanes())
        assertEquals("bass", source.laneName(1))
        val published = source.revision()
        source.setMuted(1, true)
        assertFalse(source.heard(1))
        val muted = source.revision()
        assertNotSame(published, muted)
        source.setMuted(1, true)
        assertSame(muted, source.revision())
        source.setMuted(1, false)
        assertTrue(source.heard(1))
        assertNotSame(muted, source.revision())
    }

    @Test
    fun thePlayheadWrapsAtTheLoopsEndAndIsGoneWhenStopped() {
        val engine = FakeLiveEngine()
        engine.publish(LiveJam(100.0, 8.0, emptyList()))
        engine.play()
        engine.advance(10.0)

        assertEquals(2.0, engine.position()!!.beat())
        assertSame(engine.published.last(), engine.heard())
        engine.stop()
        assertNull(engine.position())
        assertNull(engine.heard())
    }
}
