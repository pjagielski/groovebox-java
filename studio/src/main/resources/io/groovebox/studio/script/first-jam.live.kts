// The jam of the studio's guide (docs/studio.html), which builds it a track at a time.
// The first two knobs are the script's own: turn them, and look where their numbers went.

bpm = 118
beats = 16 // four bars of four

val chords = progression("Fm9 Dbmaj9 Abmaj7 Eb9")

val bright = knob("bright", 900, 200..6000)
val space = knob("space", 0.3, 0.0..1.0)

track("drums") {
    + repeat(1).sample(kick)
    + s("~ cp ~ cp").amp(0.6)
    + s("hh*16").amp("[0.5 0.2 0.35 0.2]*4")
}

track("bass") {
    + line("0@3 0@3 0@4 0@2 3@2 1@2")
        .over(chords, from = F - 36)
        .length(0.3)
        .synth("acid")
        .params("cutoff" to bright, "resonance" to 0.5)
    gain = 0.8
    fx("duck", "depth" to 0.4, "millis" to 250)
}

track("pad") {
    + chords.voiced(around = C, gap = 0.1)
        .synth("pad", amp = 0.5)
        .params("cutoff" to LFO(600, 2400, length = 4))
    gain = 0.6
    fx("reverb", "size" to 0.8, "mix" to space)
    fx("duck", "depth" to 0.7, "millis" to 400)
}

track("lead") {
    + line("""
        ~@2 3@3 4@11 | ~@6 5@2 4@2 3@6
        ~@2 2@3 3@11 | 5@3 4@3 3@2 1@8
    """).over(chords)
        .length(0.25)
        .synth("pluck")
        .params("cutoff" to bright * 2)
    gain = 0.8
    delay(level = space, echo = 0.75, echotime = 5)
}

master {
    dub(space / 3)
    stutter(times = 4, at = 15)
}
