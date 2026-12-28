package io.groovebox.studio.completion

import io.groovebox.live.host.Parameter
import io.groovebox.live.host.Way
import io.groovebox.studio.script.KotlinHighlighter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CallAtTest {
    // the caret is at the §
    private fun at(script: String): CallAt? {
        val text = script.replace("§", "")
        return CallAt.of(text, KotlinHighlighter.spans(text), script.indexOf('§'))
    }

    private fun told(script: String) = at(script)?.let { "${it.name} ${it.current}" }

    @Test
    fun theCallAndTheArgumentAtTheCaretAreFound() {
        assertEquals("scatter 0", told("scatter(§)"))
        assertEquals("delay 1", told("delay(0.5, §)"))
        assertEquals("delay 0", told("delay(0§.5, 0.2, 1)"))
        assertEquals("delay 1", told("delay(max(1, 2), 0§)"), "the commas of another call are its own")
        assertEquals("max 1", told("delay(max(1, §2), 0)"))
        assertEquals("delay 1", told("delay(0.5, (1 + §2) * 3)"), "brackets of a sum are no call")
        assertEquals("params 1", told("params(\"a, (b\" to 1, // so, (\n  \"re§\" to 2)"))
        assertEquals("sample 0", told("repeat(1).sample(\"b§\")"))
    }

    @Test
    fun outsideACallNothingIsTold() {
        assertNull(told("scatter§()"))
        assertNull(told("scatter()§"))
        assertNull(told("track(\"a\") { § }"))
        assertNull(told("track(\"a\", { § })"), "a block is code of its own")
        assertNull(told("scatter(// a§\n)"))
        assertNull(told("if (§) 1"))
        assertNull(told("fun mine(§)"))
        assertNull(told("fun Int.mine(§)"))
        assertNull(told("listOf(1)[§]"))
    }

    @Test
    fun aCallThatIsNotClosedGoesNoFurtherThanItsLine() {
        val script = "master {\n    djf(0.500)\n    scatter(§\n    // stutter(1)\n}"
        val call = at(script)!!
        assertEquals("scatter", call.name)
        assertEquals("(", script.replace("§", "").substring(call.open, call.end))
        assertNull(told("master {\n    scatter(\n    gain = §1\n}"))
        assertEquals("a(1, ", "a(1, }".substring(0, at("a(1, §}")!!.end), "nor out of its block")
    }

    @Test
    fun anArgumentGivenByNameIsFoundByIt() {
        val way = Way(listOf(Parameter("times", "Number"), Parameter("at", "Number?", optional = true), Parameter("length", "Number", optional = true)))
        fun writing(script: String) = at(script)!!.let { it.writing(way) to it.mayBe(way) }
        assertEquals(2 to true, writing("stutter(4, length = §)"))
        assertEquals(1 to true, writing("stutter(4, §)"))
        assertEquals(1 to true, writing("stutter(4, at == §)"), "that compares")
        assertEquals(-1 to false, writing("stutter(1, 2, 3, §)"))
        assertEquals(-1 to false, writing("stutter(often = §)"))
        val many = Way(listOf(Parameter("name", "String"), Parameter("params", "Pair", many = true)))
        assertEquals(1 to true, at("fx(\"a\", 1, 2, §)")!!.let { it.writing(many) to it.mayBe(many) })
    }

    // each line as it reads, with the parameter being written in stars
    private fun lines(script: String, vararg ways: Way) = Hints.of(ways.toList(), at(script)!!)
        .map { parts -> parts.joinToString { if (it.current) "*${it.text}*" else it.text } }

    @Test
    fun waysThatDifferInTypesShareALineAndThoseThatCannotBeAreLeftOut() {
        fun djf(type: String) = Way(listOf(Parameter("cutoff", type), Parameter("res", type, optional = true)))
        assertEquals(listOf("cutoff: Number | Computable, *res: Number | Computable = …*"), lines("djf(1, §)", djf("Number"), djf("Computable")))
        assertEquals(listOf("*cutoff: Number*, res: Number = …"), lines("LFO(§)", djf("Number"), djf("Double")))

        val drum = Way(listOf(Parameter("drum", "DrumVoice"), Parameter("amp", "Number", optional = true)))
        val name = Way(listOf(Parameter("smp", "String"), Parameter("amp", "Number", optional = true)))
        assertEquals(listOf("*drum: DrumVoice*, amp: Number = …", "*smp: String*, amp: Number = …"), lines("sample(§)", drum, name))
        assertEquals(listOf("smp: String, *amp: Number = …*"), lines("sample(smp = \"a\", amp = §)", drum, name))
        assertEquals(2, lines("sample(1, 2, 3§)", drum, name).size, "none fits, so all are told")
        assertEquals(listOf("*params: Pair, …*"), lines("params(1, §)", Way(listOf(Parameter("params", "Pair", many = true)))))
    }
}
