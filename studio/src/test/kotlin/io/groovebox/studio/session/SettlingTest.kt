package io.groovebox.studio.session

import io.groovebox.studio.knobs.ScriptKnobs
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.TrackSections
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SettlingTest {
    private val settling = Settling(rest = 400)
    private val knobs = """
        track("bass") {
            gain = 0.5
            fx("duck", "depth" to 0.3)
        }
    """.trimIndent().let { ScriptKnobs.of(it, KotlinHighlighter.spans(it), TrackSections.of(it).single()) }

    @Test
    fun aKnobIsToldOnceWhenItHasRestedAndNotWhileItIsTurnedAgain() {
        settling.release(knobs[0])
        assertNull(settling.rested(1_000))
        assertNull(settling.rested(1_300))
        settling.release(knobs[1])
        assertNull(settling.rested(1_500))
        assertNull(settling.rested(1_899))
        assertEquals(knobs[1], settling.rested(1_900))
        assertNull(settling.rested(5_000))
    }

    @Test
    fun aKnobForgottenAsTheScriptIsEvaluatedByHandNeverSettles() {
        settling.release(knobs[0])
        assertNull(settling.rested(1_000))
        settling.forget()
        assertNull(settling.rested(9_000))
    }
}
