package io.groovebox.livecode;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MiniNotationTest {

    @Test
    void stepsShareTheCycleEqually() {
        assertEquals(List.of(event(0.0, 0.5, "bd", 0), event(0.5, 0.5, "sd", 3)),
                MiniNotation.parse("bd sd").events());
    }

    @Test
    void aGroupRepeatedTwicePutsTheSnareOnTheBackbeat() {
        assertEquals(List.of(event(0.25, 0.25, "sd", 4), event(0.75, 0.25, "sd", 4)),
                MiniNotation.parse("[~  sd]*2").events());
    }

    @Test
    void aCommaLayersSequencesOverTheSameSpan() {
        assertEquals(List.of(event(0.0, 1.0, "bd", 1), event(0.0, 0.5, "hh", 5), event(0.5, 0.5, "hh", 5)),
                MiniNotation.parse("[bd, hh*2]").events());
    }

    @Test
    void euclideanRhythmsMatchTidalsBjorklund() {
        assertEquals(List.of(0.0, 3 / 8.0, 6 / 8.0), starts("bd(3,8)"));
        assertEquals(List.of(0.0, 2 / 8.0, 3 / 8.0, 5 / 8.0, 6 / 8.0), starts("bd(5,8)"));
        assertEquals(List.of(1 / 8.0, 3 / 8.0, 6 / 8.0), starts("bd(3,8,5)"));
    }

    @Test
    void aStepCanBeAsLongAsSeveral() {
        assertEquals(List.of(event(0.0, 6 / 16.0, "0", 0), event(6 / 16.0, 10 / 16.0, "3", 4)),
                MiniNotation.parse("0@6 3@10").events());
        assertEquals(List.of(14 / 16.0), starts("~@14 bd@2"));
        // alone it has nothing to be longer than
        assertEquals(List.of(event(0.0, 1.0, "bd", 0)), MiniNotation.parse("bd@3").events());
    }

    @Test
    void aStepWrittenOverIsThatManySteps() {
        assertEquals(starts("[~ bd] [~ bd] [~ bd] sd"), starts("[~ bd]!3 sd"));
        assertEquals(starts("bd bd bd"), starts("bd!3"));
        assertEquals(List.of(0.0, 1 / 7.0, 4 / 7.0), starts("hh bd@3!2"));
    }

    @Test
    void aLengthThatIsNoWholeNumberIsReportedRatherThanReadAsASound() {
        assertEquals(3, assertThrows(LiveCodeException.class, () -> MiniNotation.parse("bd@1.5 sd")).position());
        assertEquals(3, assertThrows(LiveCodeException.class, () -> MiniNotation.parse("bd!0")).position());
        assertThrows(LiveCodeException.class, () -> MiniNotation.parse("bd@ sd"));
    }

    @Test
    void anEventSaysWhereItsWordIsInTheSourceItCameFrom() {
        // the text starts at the tenth character of a script
        assertEquals(List.of(10, 14), MiniNotation.parse("bd [sd]", 10).events().stream().map(MiniNotation.Event::at).toList());
    }

    @Test
    void valueAtIsTheValueSoundingAtThatPoint() {
        var gains = MiniNotation.parse("[0.2 0.1]*8");

        assertEquals("0.2", gains.valueAt(0.0));
        assertEquals("0.1", gains.valueAt(1 / 16.0));
        assertEquals("0.2", gains.valueAt(2 / 16.0));
        assertNull(MiniNotation.parse("~ bd").valueAt(0.25));
    }

    @Test
    void anUnclosedGroupIsReportedWhereTheTextEnds() {
        var error = assertThrows(LiveCodeException.class, () -> MiniNotation.parse("[bd sd"));

        assertEquals(6, error.position());
    }

    private static MiniNotation.Event event(double start, double duration, String value, int at) {
        return new MiniNotation.Event(start, duration, value, at);
    }

    private static List<Double> starts(String pattern) {
        return MiniNotation.parse(pattern).events().stream().map(MiniNotation.Event::start).toList();
    }
}
