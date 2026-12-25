// Disco in A minor, the box's demo as a script:
// Am9 Fmaj9 Dm9 E7♭9, a bar each and twice round.
// The words light up as they play. Ctrl+Enter plays a change.

bpm = 120
beats = 32 // eight bars of four

val chords = progression("Am9 Fmaj9 Dm9 E7b9")

track("drums") {
    // four on the floor: a kick on every beat
    + repeat(1).sample(kick)
    // the hats as a pattern, on the eighths and softer between
    + s("hh*16").amp("[0.5 0.25]*8")
}

track("lead") {
    // in sixteenths and notes of the bar's chord: 0@6 is its root, six
    // steps long, and 1 the next note up. Two plucks ask in one bar,
    // one answers late in the next, and the last bar runs up the E7♭9
    + line("""
        0@6 3@10 | ~@14 0@2
        4@6 1@10 | ~@14 3@2
        3@6 1@10 | ~@14 3@2
        5@6 3@10 | 0@3 1@3 3@2 4@3 5@3 6@2
    """).over(chords)
        .length("0.22!3 [0.22 0.44]") // the late answer rings on
        .swing(0.02)
        .synth("pluck")
        .amp("[0.95 0.82 0.82 0.79] 0.82!3")
        // three squares, a resonant filter each pick opens less far
        .params(
            "wave" to 1, "voices" to 3, "detune" to 21.2,
            "cutoff" to 829.8, "resonance" to 0.7, "envAmount" to 3877,
        )
    // a quiet pedal on the root keeps the pulse, all but the last bar
    + line("[~ 0 0 ~] [0 0 ~ 0] [~ 0 0 ~] [0 0 ~ ~]")
        .over(chords, from = C.low()).bars(1..7)
        .length(0.08).swing(0.02)
        .synth("pluck")
        .amp("0.4 [0.5 0.4 0.4]@3!5") // every third one is up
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
    + line("[~ 0]!4 | [~ 0]!4 | [~ 0]!4 | [~ 0]!3 [~ 2]")
        .over(chords, from = E - 36)
        .length(0.48)
        .synth("sub")
        .amp("0.9 0.8!3")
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
