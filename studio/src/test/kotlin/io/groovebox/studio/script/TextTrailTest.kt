package io.groovebox.studio.script

import io.groovebox.live.source.Place
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TextTrailTest {
    private val word = Place(10, 12)
    private val line = Place(5, 20, line = true)

    @Test
    fun anEditBeforeAPlaceMovesItAndOneAfterLeavesIt() {
        val trail = TextTrail()
        trail.edited(at = 3, removed = 1, inserted = 4)
        assertEquals(Place(13, 15), trail.now(word))
        trail.edited(at = 15, removed = 0, inserted = 9)
        assertEquals(Place(13, 15), trail.now(word))
        // right in front of the word is still before it
        trail.edited(at = 13, removed = 0, inserted = 1)
        assertEquals(Place(14, 16), trail.now(word))
    }

    @Test
    fun aWordEditedIsGoneForGood() {
        val trail = TextTrail()
        trail.edited(at = 11, removed = 1, inserted = 1)
        assertNull(trail.now(word))
        trail.edited(at = 0, removed = 0, inserted = 1)
        assertNull(trail.now(word))
    }

    @Test
    fun aLineStaysThroughAnEditInItButNotThroughItsOwnRemoval() {
        val trail = TextTrail()
        trail.edited(at = 8, removed = 2, inserted = 5)
        assertEquals(Place(5, 23, line = true), trail.now(line))
        trail.edited(at = 5, removed = 18, inserted = 0)
        assertNull(trail.now(line))
        val across = TextTrail()
        across.edited(at = 0, removed = 8, inserted = 0)
        assertNull(across.now(line))
    }

    @Test
    fun aPlaceAskedForLateHasAllTheEditsAndOneAskedForOftenHasEachOnce() {
        val trail = TextTrail()
        repeat(3) {
            trail.edited(at = 0, removed = 0, inserted = 1)
            trail.now(word)
        }
        assertEquals(Place(13, 15), trail.now(word))
        assertEquals(Place(33, 34), trail.now(Place(30, 31)))
    }
}
