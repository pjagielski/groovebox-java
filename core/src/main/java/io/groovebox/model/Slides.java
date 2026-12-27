package io.groovebox.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A part's notes as they are played once its slides are taken into account. On a 303 a slide step
 * keeps the gate open into the next step and the pitch glides there, so the envelopes are not
 * struck again: the two steps are one note that changes pitch. That is what this makes of them.
 * A run of slides becomes a single note, held from the first note's start to the end of the last,
 * with a {@link Glide} to each pitch after the first; the notes slid into are not played on their
 * own.
 *
 * <p>A slide needs a line: one note at a time. A note sharing its beat with another, or sliding
 * into a beat where two start, is played as written. A slide on the part's last note has nothing
 * to go to and is only that note, since the part does not know what follows it.
 */
public final class Slides {
    private Slides() {
    }

    /** A note to play and where it glides after it starts. */
    public record Played(Note note, Glide glide) {
    }

    /** {@code notes} as they are played, in the order of their beats when any of them slides. */
    public static List<Played> of(List<Note> notes) {
        if (notes.stream().noneMatch(note -> note.slide() && note.voice() instanceof Voice.Pitch)) {
            return notes.stream().map(note -> new Played(note, Glide.NONE)).toList();
        }
        List<Note> sorted = new ArrayList<>(notes);
        sorted.sort(Comparator.comparingDouble(Note::beat));
        Map<Double, Integer> starting = new HashMap<>();
        for (Note note : sorted) {
            starting.merge(note.beat(), 1, Integer::sum);
        }
        boolean[] slidInto = new boolean[sorted.size()];
        List<Played> played = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            if (slidInto[i]) {
                continue;
            }
            Note first = sorted.get(i);
            List<Glide.Step> steps = new ArrayList<>();
            double end = first.beat() + first.durationBeats();
            int at = i;
            while (slides(sorted.get(at), starting)) {
                int next = at + 1;
                if (next == sorted.size() || !(sorted.get(next).voice() instanceof Voice.Pitch pitch)
                        || starting.get(sorted.get(next).beat()) != 1) {
                    break;
                }
                Note target = sorted.get(next);
                slidInto[next] = true;
                steps.add(new Glide.Step(target.beat() - first.beat(), pitch.midiNote()));
                end = target.beat() + target.durationBeats();
                at = next;
            }
            if (steps.isEmpty()) {
                played.add(new Played(first, Glide.NONE));
            } else {
                Note held = new Note(first.beat(), first.voice(), end - first.beat(), first.velocity(),
                        first.envelope(), first.slide());
                played.add(new Played(held, new Glide(steps)));
            }
        }
        return played;
    }

    private static boolean slides(Note note, Map<Double, Integer> starting) {
        return note.slide() && note.voice() instanceof Voice.Pitch && starting.get(note.beat()) == 1;
    }
}
