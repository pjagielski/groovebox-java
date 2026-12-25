// "Still D.R.E." remade, as in the post about it, written for punkt:
// https://livecoding-recipes.github.io/live-coding/remake/2021/04/24/recreating-still-dre-in-kotlin.html
//
// The recordings are not in this repository. Their folders are found from where the studio starts,
// the root of the repository; a loop is a file <bpm>_<beats>_<name>.wav in the folder loops.
sounds("../punkt-work")
sounds("../kotlin-tracker/sounds") // solenoid_3 and echoes-beat are only here

bpm = 96
beats = 8

val scale = Scale(A, minor)
val progression = listOf(
    Chord.I.inversion(1),              // Am
    Chord.V.sus4().inversion(2).low(), // Emsus4
    Chord.V.inversion(2).low(),        // Em
)
val (Am, Emsus4, Em) = progression

// a chord's notes are not struck together: the second and the third come a moment late
fun Step.late(by: Double) = copy(beat = beat + by)

track("piano") {
    gain = 0.47
    + scale.high()
        .phrase(chords(listOf(Am to 8, Emsus4 to 3, Em to 5).flatMap { (chord, times) -> List(times) { chord } }), repeat(0.5))
        .every(3, { it.late(0.04) }, from = 1)
        .every(3, { it.late(0.09) }, from = 2)
        .synth("piano")
    delay(level = 0.35, echo = 1.25, echotime = 4.0)
    reverb(level = 0.5, drywet = 0.15, damp = 0.4)
}

// the left hand, which the bass plays an octave under
val (a, b, e) = listOf(0, 1, -3)
fun Scale.bass() = low().low().phrase(
    degrees(listOf(a, null, b, null, e, null, e)), // a, b to e, e
    cycle(1.5, 1.5, 0.75, 0.25),
)

track("left hand") {
    gain = 0.43
    + scale.bass().synth("piano")
}

track("bass") {
    // the bass of the disco example: five detuned squares over a sub, an open driven filter
    + scale.low().bass()
        .synth("sub").amp(0.9)
        .params(
            "wave" to 1, "voices" to 5, "detune" to 18.06,
            "cutoff" to 4338, "drive" to 0.413,
        )
    gain = 1.0
    fx("duck", "depth" to 0.32, "millis" to 250)
    fx("crush", "crush" to 0.19)
}

track("drums") {
    gain = 0.28
    + cycle(1.25, 0.75, 2.0).sample("bd_haus").amp(1.25)
    + repeat(2.0).sample("sd", at = 1.0).amp(0.85)
    + repeat(2.0).sample("snare_3", at = 1.0).amp(0.3).chop(2)
    + repeat(2.0).sample("hho", at = 0.5).amp(1.25)
}

// What is left of another "still", muted: the M on a pad brings a track in.
// https://github.com/pjagielski/kotlin-tracker/blob/master/osc/src/main/resources/kts/still.kts
val ll = 4

track("loops") {
    gain = 0.13
    mute()
    + cycle(ll).loop("solenoid_3", ll, at = 0.5).waveDist(0.25).amp(1.2)
    + cycle(ll).loop("echoes-beat", ll, startBeat = 4)
    + repeat(ll).loop("mk-hats", ll).waveDist(0.15).amp(0.4)
}

track("vox") {
    gain = 0.24
    mute()
    + cycle(ll).loop("mk-vox-A", ll).dist(0.25)
}

// two arpeggios over the same chords, crossing between the ears
track("tb303") {
    gain = 0.4
    mute()
    + scale.low()
        .phrase(degrees(cycle(progression).flatMap { arp(it, 3, ArpType.UPDOWN) }), cycle(0.25))
        .every(3, Step::low, 1)
        .synth("tb303")
        .params("res" to 0.25, "wave" to 0, "start" to 200)
        .params("cutoff" to LFO(2500, 1500, 8))
        .params("pan" to LFO(-0.75, 0.75, 6))
        .chop(cycle(1, 2))
        .waveDist(1.0) // 0.25 in punkt, whose fold was far harder
    djf(LFO(0.75, 0.89, 4))
    delay(level = 0.5, echo = 0.75, echotime = 6.0)
    reverb(level = 0.1, drywet = 0.3, damp = 0.2)
}

track("plaits") {
    gain = 0.27
    mute()
    + scale.low()
        .phrase(degrees(cycle(progression.reversed()).flatMap { arp(it, 4, ArpType.UPDOWN) }), cycle(0.5, 0.25))
        .every(3, Step::low, 1)
        .synth("funk") // for Plaits' formants, the box's two saws through a band-pass
        .params("pan" to LFO(0.75, -0.75, 8))
        .waveDist(LFO(1.0, 1.5, 6))
    djf(LFO(0.75, 0.89, 4))
    delay(level = 0.5, echo = 0.75, echotime = 6.0)
    reverb(level = 0.1, drywet = 0.3, damp = 0.2)
}

track("extras") {
    gain = 0.33
    mute()
    + cycle(2, 4).sample("devs", at = 0.75).amp(0.75).dist(0.25)
    + repeat(ll).loop("dl-attic", ll, startBeat = 2).chop(0.5)
}
