package io.groovebox.live.pattern

import io.groovebox.live.melody.Chord
import io.groovebox.live.source.ScriptRun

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
    var index = if (type == ArpType.DOWNUP) degs.lastIndex else 0
    var direction = 0
    return List(count) {
        ScriptRun.check()
        val degree = degs[index]
        if (type.nextFuncs[direction](index) !in degs.indices) {
            direction = (direction + 1) % type.nextFuncs.size
        }
        index = Math.floorMod(type.nextFuncs[direction](index), degs.size)
        degree
    }
}
