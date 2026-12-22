// Disco in A minor, the box's demo as a script:
// Am9 Fmaj9 Dm9 E7♭9, a bar each and twice round.
// The same as the other disco, with cycle and repeat in place of
// patterns in strings. Ctrl+Enter plays a change.

bpm = 120
beats = 32 // eight bars of four

val chords = progression("Am9 Fmaj9 Dm9 E7b9")

track("drums") {
    // four on the floor, the hats on the eighths, softer between
    + repeat(1).sample(kick)
    + repeat(0.5).sample(closedHat, amp = 0.5)
    + repeat(0.5).sample(closedHat, at = 0.25, amp = 0.25)
}

track("lead") {
    // a phrase is notes of the bar's chord, 0 its root and 1 the next
    // one up, and the beats from each to the next. Two plucks ask in
    // one bar, one answers late in the next, the last bar runs up
    + chords.phrase(
        cycle(0, 3, 0, 4, 1, 3, 3, 1, 3, 5, 3, 0, 1, 3, 4, 5, 6),
        cycle(3.of(1.5, 6.0, 0.5).then(1.5, 2.5).then(2.of(0.75, 0.75, 0.5))),
    ).swing(0.02)
        .length(cycle(3.of(0.22, 0.22, 0.44).then(7.of(0.22)).then(0.44)))
        .synth("pluck")
        .amp(cycle(3.of(0.95, 0.82, 0.82).then(0.95, 0.82, 0.95, 0.79).then(4.of(0.82))))
        // three squares, a resonant filter each pick opens less far
        .params(
            "wave" to 1, "voices" to 3, "detune" to 21.2,
            "cutoff" to 829.8, "resonance" to 0.7, "envAmount" to 3877,
        )
    // a quiet pedal on the root keeps the pulse, all but the last bar
    + chords.phrase(
        repeat(0),
        cycle(0.25, 0.5, 0.25, 0.5, 0.5, 0.25, 0.5, 0.25, 1.0),
        at = 0.25, from = C.low(),
    ).bars(1..7).swing(0.02)
        .length(0.08)
        .synth("pluck").amp(cycle(4.of(0.5, 0.4).then(0.5)))
    delay(level = 0.46, echo = 0.75, echotime = 6.3) // a dotted eighth apart
    fx("reverb", "size" to 0.7, "mix" to 0.22)
}

track("pad") {
    // four notes of each chord round g3, the root left to the bass,
    // each held to just before the next so the two do not smear
    + chords.voiced(around = G.low(), gap = 0.1)
        .synth("pad", amp = 0.5)
        .params(
            "detune" to 24.35, "release" to 0.733,
            "cutoff" to 1506, "resonance" to 0.5,
        )
    gain = 0.45
    fx("reverb", "size" to 0.8, "mix" to 0.35)
    // ducked deep under each kick: the pad breathes with the beat
    fx("duck", "depth" to 0.81, "millis" to 420)
}

track("bass") {
    // each chord's root as low as a sub bass still carries, between
    // the kicks, and G♯ at the very end to lead back to A
    + chords.phrase(
        cycle(15.of(0).then(2)), repeat(1),
        at = 0.5, from = E - 36,
    ).length(0.48)
        .synth("sub").amp(cycle(0.9, 0.8, 0.8, 0.8))
        // five detuned squares, an open driven filter: heard on small
        // speakers too, not only felt
        .params(
            "wave" to 1, "voices" to 5, "detune" to 18.06,
            "cutoff" to 4338, "drive" to 0.413,
        )
    gain = 0.9
    fx("duck", "depth" to 0.32, "millis" to 250)
    fx("crush", "crush" to 0.19)
}
