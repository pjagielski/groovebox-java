package io.groovebox.live.pattern

import io.groovebox.live.melody.Chord

/** Which way an arpeggio walks through its degrees, and whether it turns at the ends. */
enum class ArpType(val nextFuncs: List<(Int) -> Int>) {
    UP(listOf(Int::inc)), DOWN(listOf(Int::dec)), UPDOWN(listOf(Int::inc, Int::dec)), DOWNUP(listOf(Int::dec, Int::inc))
}

/** [count] degrees of an arpeggio over the degrees from [start] on, as punkt's first `arp` took them. */
@Deprecated("for backwards compatibility", ReplaceWith("arp(degs, count, type)"))
fun arp(start: Int, arp: Int, count: Int, type: ArpType = ArpType.UP): List<Int> {
    return arp((start..(start + arp) / type.nextFuncs.count()).toList(), count, type)
}

/** [count] degrees of an arpeggio over [chord]. */
fun arp(chord: Chord, count: Int, type: ArpType = ArpType.UP): List<Int> {
    return arp(chord.degrees(), count, type)
}

/** [count] degrees of an arpeggio over [degs], walking as [type] says and wrapping at the ends. */
fun arp(degs: List<Int>, count: Int, type: ArpType = ArpType.UP): List<Int> {
    val start = ArpStep(emptyList(), 0, type.nextFuncs[0])

    return endlessly(listOf(1)).take(count)
        .foldIndexed(start) { idx, step, _ ->
            val (result, curIdx, curFunc) = step
            val cur = degs[curIdx]
            val nextComputed = curFunc(curIdx)
            val nextIdx = when {
                nextComputed < degs.count() && nextComputed >= 0 -> nextComputed
                nextComputed < 0 -> degs.count() - 1
                else -> 0
            }
            // The direction turns every (degrees + 1) steps. punkt took it from the first
            // `count` of an endless cycle of directions, which ran past their end for a
            // turning arpeggio over a single degree; the cycle's value is this remainder.
            val funIdx = (idx + 1) * type.nextFuncs.count() / (degs.count() + 1)
            val nextFunc = type.nextFuncs[funIdx % type.nextFuncs.count()]
            ArpStep(result + cur, nextIdx, nextFunc)
        }.result
}

private data class ArpStep(
    val result: List<Int>,
    val curIdx: Int,
    val curFunc: (Int) -> Int
)
