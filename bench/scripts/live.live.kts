// The studio's worst day: every kind of sound it has at once, each through effects of its own, so
// the engine carries more than any of the examples asks of it. The bench changes the number below
// on each recompile, and with it notes of a live synth, notes that are rendered whole and knobs.
val variant = 0

bpm = 124
beats = 16

val chords = progression("Am9 Fmaj9 Dm9 E7b9")
val scale = Scale(A, minor)

track("drums") {
    + repeat(1).sample(kick)
    + repeat(2.0).sample(snare, at = 1.0).waveDist(0.2)
    + s("hh*16").amp("[0.5 0.25]*8")
    gain = 0.8
    reverb(level = 0.3, drywet = 0.15, damp = 0.4)
}

// a pad of four held notes, each of seven saws
track("pad") {
    + chords.voiced(around = G.low(), gap = 0.1).synth("pad", amp = 0.5)
        .params("voices" to 7, "detune" to 24.35, "release" to 1.2, "cutoff" to 1500 + 100 * (variant % 5))
    gain = 0.4
    fx("reverb", "size" to 0.8, "mix" to 0.35)
    fx("duck", "depth" to 0.8, "millis" to 420)
}

track("bass") {
    + line("[~ 0]!4").over(chords, from = E - 36).length(0.48).synth("sub").amp(0.9)
        .params("wave" to 1, "voices" to 5, "detune" to 18.06, "cutoff" to 4338, "drive" to 0.413)
    gain = 0.8
    fx("duck", "depth" to 0.32, "millis" to 250)
    fx("crush", "crush" to 0.19)
}

// a new line on each recompile, with a filter an LFO turns
track("acid") {
    + scale.low().phrase(degrees(cycle((0..4) + (variant % 7))), cycle(0.25)).synth("tb303")
        .params("res" to 0.4).params("cutoff" to LFO(400, 3000, 8), "pan" to LFO(-0.6, 0.6, 6))
    gain = 0.3
    delay(level = 0.4, echo = 0.75, echotime = 6.0)
    reverb(level = 0.3, drywet = 0.3, damp = 0.4)
}

track("lead") {
    + line("0@3 1@3 3@2 4@3 5@3 6@2").over(chords).length(0.4).synth("pluck").amp(0.7)
        .params("wave" to 1, "voices" to 3, "detune" to 21.2, "cutoff" to 830, "resonance" to 0.7, "envAmount" to 3877)
    gain = 0.5
    delay(level = 0.46, echo = 0.75, echotime = 6.3)
    fx("reverb", "size" to 0.7, "mix" to 0.22)
}

// the piano's notes are rendered whole, ahead of the audio thread, and some are new each time
track("piano") {
    + scale.high().phrase(degrees(cycle(listOf(0, 2, 4, 7, variant % 12))), cycle(0.5)).synth("piano")
    gain = 0.4
    delay(level = 0.35, echo = 1.25, echotime = 4.0)
    reverb(level = 0.5, drywet = 0.15, damp = 0.4)
}
