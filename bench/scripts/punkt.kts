import pl.pjagielski.punkt.config.TrackConfig
import pl.pjagielski.punkt.melody.*
import pl.pjagielski.punkt.melody.Intervals.*
import pl.pjagielski.punkt.pattern.*

{ config: TrackConfig ->
    val variant = 0 // VARIANT
    val scale = Scale(C.sharp(), minor)
    val penta = Scale(C.sharp(), pentatonic)

    patterns(beats = 8) {
        + repeat(1).sample("bd_haus", amp = 0.7)
        + cycle(0.75, 1.25).sample("claps", at = 0.75, amp = 0.7)
        + repeat(1).sample("hat_2", at = 0.5, amp = 0.5f)

        + scale.low()
            .phrase(
                degrees(listOf(0, -4, -2, -1).flatMap { listOf(it, it, it) }),
                cycle(0.75, 0.75, 0.5))
            .synth("tr808", amp = 0.5f)

        + penta.low()
            .phrase(degrees(cycle(cycle((0..4)).take(8 + variant % 4).toList())), cycle(0.25))
            .synth("tb303", amp = 0.4f)
    }
}
