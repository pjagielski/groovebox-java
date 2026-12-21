// A first jam for the studio: drums, an acid line and a lead over eight beats.
// Change something and press Ctrl+Enter: it is heard from the next loop on.
// Ctrl+Shift+Enter plays it at once.

bpm = 124
beats = 8

val scale = Scale(C.sharp(), minor)
val lfo = LFO(1000, 3200, length = 1.5)
val progression = listOf(Chord.I, Chord.IV, Chord.VI, Chord.VII)

track("drums") {
    + repeat(1).sample(kick)                    // every beat, from the first
    + repeat(2).sample(clap, at = 1.0)          // every other beat, from the second
    + repeat(1).sample(closedHat, at = 0.5, amp = 0.5f)
}

track("acid") {
    + scale.low()
        .phrase(degrees(cycle(cycle(0..4).take(10).toList())), cycle(0.25))
        .synth("tb303", amp = 0.2f)
        .params("sus" to 0.3, "dec" to 0.2, "start" to 100)
        .params("cutoff" to lfo)
    delay(level = 0.25, echo = 0.75)
}

track("lead") {
    + scale
        .phrase(progression.flatMap { listOf(it, null, it) }.toDegrees(), cycle(1.0, 0.25, 0.75))
        .synth("lead", amp = 0.25f)
        .params("cutoff" to 1500)
    reverb(level = 0.6, drywet = 0.5, damp = 0.5)
}
