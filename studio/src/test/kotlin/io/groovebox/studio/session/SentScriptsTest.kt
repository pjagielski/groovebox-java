package io.groovebox.studio.session

import io.groovebox.live.LiveJam
import io.groovebox.studio.script.TextTrail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class SentScriptsTest {
    private val scripts = SentScripts()
    private val first = "a\nb\nc\nd\ne"

    private fun jam() = LiveJam.silent().copy()

    private fun send(text: String, sounding: LiveJam? = null, asked: Boolean = true) =
        SentScripts.Sent(jam(), TextTrail(), text, text, asked).also { scripts.add(it, sounding) }

    private fun arrived(sent: SentScripts.Sent, text: String) = scripts.arrived(sent).map { text.substring(it.start, it.end) }

    @Test
    fun theNewLinesAreToldOnceWhenTheScriptIsHeard() {
        val one = send(first)
        assertEquals(first.lines(), arrived(one, first))
        assertEquals(emptyList<String>(), arrived(one, first))
        val text = first.replace("c", "new")
        val two = send(text, sounding = one.jam)
        assertSame(one, scripts.of(one.jam))
        assertEquals(listOf("new"), arrived(two, text))
    }

    @Test
    fun aScriptNeverHeardIsNotWhatTheNextIsNewAgainst() {
        val one = send(first)
        scripts.arrived(one)
        val skipped = send(first.replace("b", "x"), sounding = one.jam)
        val text = first.replace("b", "x").replace("d", "y")
        val two = send(text, sounding = one.jam)
        assertSame(skipped, scripts.of(skipped.jam), "it may be the next one heard all the same")
        assertEquals(listOf("x", "y"), arrived(two, text))
        send(text, sounding = two.jam)
        assertNull(scripts.of(skipped.jam))
        assertNull(scripts.of(one.jam))
    }

    @Test
    fun aNumberTurnedByAKnobIsHeardAlreadyAndNotNew() {
        val one = send(first)
        scripts.arrived(one)
        val turned = first.replace("b", "0.75")
        scripts.rewritten(first, turned)
        val again = send(turned, sounding = one.jam, asked = false)
        assertEquals(emptyList<String>(), arrived(again, turned))
        val text = turned.replace("d", "y")
        assertEquals(listOf("y"), arrived(send(text, sounding = again.jam), text))
    }

    @Test
    fun aKnobTurnedBeforeTheScriptIsHeardLeavesItsLinesWhereTheyWereWritten() {
        scripts.arrived(send(first))
        val text = first.replace("d", "y")
        val two = send(text)
        scripts.rewritten(text, text.replace("a", "0.125"))
        // the places are of the text the trail began at, which it takes on from there
        assertEquals(listOf("a", "y"), arrived(two, text))
    }

    @Test
    fun aJamTurnedIsStillTheScripts() {
        val one = send(first)
        val turned = jam()
        scripts.turn { turned }
        assertSame(one, scripts.of(turned))
        assertNull(scripts.of(null))
    }
}
