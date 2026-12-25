package io.groovebox.studio.score

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RollsTest {
    private val rolls = Rolls()

    private fun shown() = listOf("bass", "drums").filter(rolls::shown)

    @Test
    fun oneTrackIsHiddenAndShownByItself() {
        rolls.toggle("bass")
        assertEquals(listOf("drums"), shown())
        rolls.toggle("bass")
        assertEquals(listOf("bass", "drums"), shown())
    }

    @Test
    fun allAreHiddenButOneThatIsShownAfter() {
        rolls.all(false)
        assertEquals(emptyList<String>(), shown())
        rolls.toggle("drums")
        assertEquals(listOf("drums"), shown())
    }

    @Test
    fun allMeansThoseSetByThemselvesToo() {
        rolls.toggle("bass")
        rolls.all(false)
        assertEquals(emptyList<String>(), shown())
        rolls.toggle("bass")
        rolls.all(true)
        assertEquals(listOf("bass", "drums"), shown())
    }

    @Test
    fun anotherScriptStartsWithAllOfThemAlike() {
        rolls.all(false)
        rolls.toggle("bass")
        rolls.forget()
        assertEquals(emptyList<String>(), shown())
    }
}
