package io.groovebox.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SlidesTest {
    private static Note note(double beat, int pitch, double length, boolean slide) {
        return new Note(beat, new Voice.Pitch(pitch), length, .7f, Envelope.NONE, slide);
    }

    @Test
    void notesWithoutSlidesArePlayedAsWritten() {
        var notes = List.of(note(1, 60, .5, false), note(0, 62, .5, false));
        assertEquals(List.of(new Slides.Played(notes.get(0), Glide.NONE), new Slides.Played(notes.get(1), Glide.NONE)),
                Slides.of(notes));
    }

    @Test
    void aRunOfSlidesIsOneNoteGlidingToEachPitchAfterTheFirst() {
        var notes = List.of(note(.75, 60, .125, false), note(.5, 67, .125, false),
                note(0, 60, .25, true), note(.25, 63, .25, true));
        assertEquals(List.of(
                new Slides.Played(note(0, 60, .625, true),
                        new Glide(List.of(new Glide.Step(.25, 63), new Glide.Step(.5, 67)))),
                new Slides.Played(notes.get(0), Glide.NONE)
        ), Slides.of(notes));
    }

    @Test
    void aSlideNeedsOneNoteAtATimeOnBothSides() {
        var chord = List.of(note(0, 60, .25, true), note(0, 64, .25, false), note(.25, 67, .25, false));
        assertEquals(chord.stream().map(n -> new Slides.Played(n, Glide.NONE)).toList(), Slides.of(chord));
        var intoChord = List.of(note(0, 60, .25, true), note(.25, 64, .25, false), note(.25, 67, .25, false));
        assertEquals(intoChord.stream().map(n -> new Slides.Played(n, Glide.NONE)).toList(), Slides.of(intoChord));
    }

    @Test
    void aSlideOnTheLastNoteHasNothingToGoTo() {
        var notes = List.of(note(0, 60, .125, false), note(.25, 55, .25, true));
        assertEquals(notes.stream().map(n -> new Slides.Played(n, Glide.NONE)).toList(), Slides.of(notes));
    }

    @Test
    void aDrumDoesNotSlide() {
        var notes = List.of(new Note(0, Drum.KICK, .25, 1, Envelope.NONE, true), note(.25, 60, .25, false));
        assertEquals(notes.stream().map(n -> new Slides.Played(n, Glide.NONE)).toList(), Slides.of(notes));
    }
}
