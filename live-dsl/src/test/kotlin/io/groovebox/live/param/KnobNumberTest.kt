package io.groovebox.live.param

import io.groovebox.live.jam
import io.groovebox.live.fx.lpf
import io.groovebox.live.pattern.kick
import io.groovebox.live.pattern.repeat
import io.groovebox.live.pattern.sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KnobNumberTest {
    @Test
    fun aScriptCanStillCopyAScaledKnobWithANewSetting() {
        val scaled = knob("open", 800, 200..4000) * 2
        assertEquals(2000.0, scaled.copy(at = 1000.0).toDouble())
        assertEquals(4000.0, (scaled + scaled).copy(at = 1000.0).toDouble())
    }

    @Test
    fun aParamRemembersBothKnobsInItsSum() {
        val a = knob("a", 2, 1..10)
        val b = knob("b", 3, 1..10)
        val made = jam { track("lead") { hpf(a + b) } }
        assertEquals(listOf("a", "b"), made.knobs().map { it.name })
    }

    @Test
    fun aKnobTurnsEverywhereItOccursInAnExpression() {
        val a = knob("a", 2, 1..10)
        assertEquals(10.0, (a + a).turned(5).toDouble())
        assertEquals(25.0, (a * a).turned(5).toDouble())
    }

    @Test
    fun eitherKnobCanTurnInACalculatedGain() {
        val a = knob("a", 2, 1..10)
        val b = knob("b", 3, 1..10)
        val made = jam { track("lead") { gain = (a * b - a) / b * 0.5 } }
        val gain = made.tracks.single().gainKnob!!
        assertEquals(listOf("a", "b"), made.knobs().map { it.name })
        assertEquals(0.75, gain.turned("b", 4).toDouble())
        assertEquals(1.5, gain.turned("b", 4).turned("a", 4).toDouble())
        assertEquals((a * b - a) / b * 0.5, gain)
    }

    @Test
    fun differentDefinitionsOfOneKnobInASumAreRefused() {
        assertRefused("Two knobs are called open") {
            jam { track("lead") { gain = knob("open", 1, 0..5) + knob("open", 2, 0..5) } }
        }
    }

    @Test
    fun aNumberWorkedOutFromAKnobTurnsWithIt() {
        val open = knob("open", 800, 200..4000)
        assertEquals(800, open.toInt())
        assertEquals(850.0, (open / 2 * 2 + 50).toDouble())
        assertEquals(1050.0, (open / 2 * 2 + 50).turned(1000).toDouble())
        assertEquals(-900.0, (100 - open).turned(1000).toDouble())
        assertEquals(2100.0, (100 + 2 * open).turned(1000).toDouble())
        assertEquals(-1000.0, (-open).turned(1000.0).toDouble())
        // two scripts that write the same make the same jam, or a knob at rest would be sent again
        assertEquals(knob("open", 800.0, 200..4000) * 2, open * 2)
    }

    @Test
    fun aKnobThatCannotTurnOrStandsOutsideItsRangeIsRefused() {
        assertRefused("nowhere") { knob("open", 1, 5..5) }
        assertRefused("5000") { knob("open", 5000, 200..4000) }
        assertRefused("name") { knob(" ", 0.5, 0.0..1.0) }
    }

    @Test
    fun aJamKnowsTheKnobsItsParamsAndGainsCameFrom() {
        val open = knob("open", 800, 200..4000)
        val loud = knob("loud", 0.5, 0.0..1.0)
        val made = jam(beats = 4) {
            track("a") {
                gain = loud
                + repeat(2).sample(kick).lpf(open)
                delay(level = loud, echo = 0.5)
            }
            master { dub(loud) }
        }
        assertEquals(listOf("loud", "loud", "open", "open", "loud"), made.knobs().map { it.name })
        assertEquals(0.5f, made.tracks.single().gain)
    }

    @Test
    fun twoKnobsOfOneNameAreRefused() {
        assertRefused("Two knobs are called open") {
            jam {
                track("a") { pan(knob("open", 0.1, 0.0..1.0)) }
                track("b") { pan(knob("open", 0.2, 0.0..1.0)) }
            }
        }
    }

    private fun assertRefused(why: String, make: () -> Unit) {
        val message = assertThrows(IllegalArgumentException::class.java) { make() }.message!!
        assertTrue(why in message, message)
    }
}
