package io.groovebox.studio.completion

import io.groovebox.live.host.KotlinScriptHost
import io.groovebox.live.host.Suggestion
import io.groovebox.live.host.Suggestion.Call
import io.groovebox.studio.script.KotlinHighlighter
import io.groovebox.studio.script.TrackSections
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class SuggestionsTest {
    // the caret is at the §
    private fun typing(script: String): Typing? {
        val text = script.replace("§", "")
        return Typing.at(text, KotlinHighlighter.spans(text), script.indexOf('§'))
    }

    private fun named(script: String) = typing(script)?.named

    // the script after [suggestion] is picked, with the caret in it
    private fun picked(script: String, suggestion: Suggestion): String {
        val text = script.replace("§", "")
        val typing = typing(script)!!
        val done = Offer(suggestion).completing(text, typing)
        return StringBuilder(text.replaceRange(typing.start, typing.end, done.text)).insert(typing.start + done.caret, "§").toString()
    }

    @Test
    fun theWordAtTheCaretIsCompletedAndACommentATextAndANumberAreNot() {
        assertEquals(Typing(4, 7, "re"), typing("    re§p"))
        assertEquals(Typing(10, 10, ""), typing("repeat(1).§"))
        assertNull(typing("// re§"))
        assertNull(typing("track(\"ba§\")"))
        assertNull(typing("line(\"0 ~§ 3\")"))
        assertNull(typing("gain = 1.5f§"))
        assertEquals("", typing("track(\"a\")§")?.typed, "a string that is closed is over")
    }

    @Test
    fun aDotOfANumberOrARangeAsksForNothing() {
        fun asks(text: String) = Typing.followsADot(text, text.length)
        assertTrue(asks("chords."))
        assertTrue(asks("repeat(1)."))
        assertTrue(asks("\"a\"."))
        assertTrue(asks("repeat(1)\n    ."), "a call may go on in the next line")
        assertFalse(asks("0.."))
        assertFalse(asks("chords"))
        assertFalse(asks("."))
    }

    @Test
    fun aStringIsAskedForByTheCallItIsGivenTo() {
        assertEquals(Named.Synth, named("+x.synth(\"ac§\")"))
        assertEquals(Named.Synth, named("+x.synth(\"§"), "a string just begun")
        assertEquals(Named.Sample, named("sample(\"§\")"))
        assertEquals(Named.Loop, named("loop(\"br§\", 16)"))
        assertNull(named("loop(\"break\", beats(\"§\"))"))
        assertEquals(Named.SynthParam, named("params(\"cutoff\" to LFO(1, 2, 3), // so\n  \"re§\" to 2)"))
        assertNull(named("params(\"cutoff\" to \"§\")"), "what follows `to` is a value")
        assertEquals(Named.Effect, named("fx(\"§\")"))
        assertEquals(Named.EffectParam("lpf"), named("fx(\"lpf\", \"cutoff\" to f(1, 2), \"r§\")"))
        assertNull(named("track(\"§\")"))
    }

    @Test
    fun aNameIsWrittenWithTheBracketsItNeeds() {
        assertEquals("beats§", picked("be§", Suggestion("beats")))
        assertEquals("mute()§", picked("mu§", Suggestion("mute", Call.EMPTY)))
        assertEquals("x.phrase(§)", picked("x.ph§", Suggestion("phrase", Call.ARGUMENTS)))
        assertEquals("master { § }", picked("m§", Suggestion("master", Call.BLOCK)))
        assertEquals("x.synth(\"§\")", picked("x.§", Suggestion("synth", Call.ARGUMENTS)))
        // the brackets that are there are kept, and the rest of the old word is not
        assertEquals("x.sample§(kick)", picked("x.lo§op(kick)", Suggestion("sample", Call.ARGUMENTS)))
    }

    @Test
    fun aParameterIsWrittenWithItsEqualsSignAndComesFirst() {
        val chance = Suggestion("chance", type = "Number", parameter = true)
        assertEquals("scatter(chance = §)", picked("scatter(ch§)", chance))
        assertEquals("scatter(chance§ = 1)", picked("scatter(ch§ = 1)", chance))

        // one name may be a parameter and a function besides, and those are two offers
        val at = Suggestion("at", type = "Number?", parameter = true)
        val ranked = Suggestions.rank(listOf(Suggestion("at", Call.ARGUMENTS), Suggestion("sample", Call.ARGUMENTS), chance, at, chance.copy(type = "Computable")), "")
        assertEquals(listOf("at" to true, "chance" to true), ranked.take(2).map { it.suggestion.name to it.suggestion.parameter })
        assertEquals(4, ranked.size)
    }

    @Test
    fun aNameInAStringEndsTheString() {
        assertEquals("synth(\"acid\"§)", picked("synth(\"a§\")", Suggestion("acid")))
        assertEquals("synth(\"acid\"§)", picked("synth(\"a§)", Suggestion("acid")))
        assertEquals("fx(\"lpf\"§).amp(\"1\")", picked("fx(\"§).amp(\"1\")", Suggestion("lpf")))
    }

    @Test
    fun theJamsNamesComeFirstAndOneNameIsOneOffer() {
        val found = listOf(
            Suggestion("equals", Call.ARGUMENTS), Suggestion("associate", Call.BLOCK), Suggestion("synth", Call.ARGUMENTS),
            Suggestion("sample", Call.ARGUMENTS, "(DrumVoice)"), Suggestion("sample", Call.ARGUMENTS, "(String)"), Suggestion("warm"),
        )
        val ranked = Suggestions.rank(found, "val warm = 1")
        assertEquals(listOf("sample", "synth", "warm", "associate", "equals"), ranked.map { it.suggestion.name })
        assertEquals(1, ranked.first().more)
    }

    @Test
    fun aWordFindsTheNamesItBeginsAndThenThoseItIsIn() {
        val offers = listOf("closedHat", "hash", "openHat", "that").map { Offer(Suggestion(it)) }
        fun found(typed: String) = Suggestions.matching(offers, typed).map { it.suggestion.name }
        assertEquals(listOf("hash", "closedHat", "openHat", "that"), found("ha"))
        assertEquals(listOf("hash"), found("h"))
        assertEquals(4, found("").size)
    }

    @Test
    fun theOtherTracksAreLeftOutOfTheQuestionAndTheWordToo() {
        fun question(script: String): String {
            val text = script.replace("§", "")
            val spans = KotlinHighlighter.spans(text)
            val (asked, at) = Suggestions.question(text, TrackSections.of(text, spans), Typing.at(text, spans, script.indexOf('§'))!!)
            return StringBuilder(asked).insert(at, "§").toString()
        }
        val before = "val warm = 1\ntrack(\"a\") {\n    +s(\"bd\")\n}\n"
        val after = "\ntrack(\"c\") {\n    gain = 2\n}\nval cold = 2"
        assertEquals("val warm = 1\n\ntrack(\"b\") {\n    +warm.§\n}\n\nval cold = 2",
            question("${before}track(\"b\") {\n    +warm.sa§mp\n}$after"))
        assertEquals("val warm = 1\n\n§\n\nval cold = 2", question("${before}be§$after"))
        // one that gives its name to something is needed for it
        assertEquals("val a = track(\"a\") { }\n§", question("val a = track(\"a\") { }\n§"))
    }

    @Test
    fun aBracketOrAQuoteThatIsThereIsGonePast() {
        fun there(line: String, letter: String) = Suggestions.isThere(line.replace("§", ""), line.indexOf('§'), letter)
        assertTrue(there("sample(\"bd\"§)", ")"))
        assertTrue(there("sample(\"bd§\")", "\""))
        assertFalse(there("f(g(1§)", ")"), "this one closes the other bracket")
        assertFalse(there("sample(§)", "\""))
        assertFalse(there("s(§\"bd\")", "\""), "a string begins here")
        assertFalse(there("f(1)§", ")"))
    }

    @Test
    fun theRecordingsOfAScriptAreOfferedAfterTheKit(@TempDir home: Path) {
        val kit = Files.createDirectories(home.resolve("mine/samples"))
        Files.createFile(kit.resolve("bd_haus.wav"))
        Files.createDirectories(home.resolve("mine/loops"))
        Files.createFile(home.resolve("mine/loops/120_16_break.wav"))
        val names = KnownNames(io.groovebox.live.engine.Recordings(home))

        val script = "// sounds(\"gone\")\nsounds(\"mine\")\nsounds(\"missing\")"
        val folders = Suggestions.folders(script, KotlinHighlighter.spans(script))
        assertEquals(listOf("mine", "missing"), folders)
        val samples = names.of(Named.Sample, folders)
        assertEquals("kick", samples.first())
        assertTrue("bd_haus" in samples, "$samples")
        assertEquals(listOf("break"), names.of(Named.Loop, folders))
        assertTrue("acid" in names.of(Named.Synth, emptyList()))
        assertEquals(listOf("cutoff", "res", "resonance"), names.of(Named.EffectParam("lpf"), emptyList()))
    }

    /** The names put first are a list kept by hand, so each has to be one the compiler offers somewhere. */
    @Test
    fun theNamesPutFirstAreTheDslsOwn() {
        val places = listOf(
            "§", "track(\"a\") { § }", "master { § }", "repeat(1).§", "repeat(1).phrase().§", "s(\"bd\").§",
            "repeat(1).phrase().synth(\"acid\").§", "progression(\"Am9 C\").§", "chord(\"Am9\").§", "Scale(C, minor).§", "Chord.I.§", "3.of(1.5).§",
            "C.§", "cycle(1).§", "1.§", "line(\"0 1\").§", "listOf(s(\"bd\")).§", "degrees(cycle(0)).§",
        )
        val offered = KotlinScriptHost(warmUp = false).use { host ->
            places.flatMap { place -> host.complete(place.replace("§", ""), place.indexOf('§')).get(60, TimeUnit.SECONDS).map { it.name } }.toSet()
        }
        assertEquals(emptySet<String>(), Suggestions.first - offered)
    }
}
