package io.groovebox.studio.session

import io.groovebox.live.LiveJam
import io.groovebox.live.source.Place
import io.groovebox.studio.script.TextTrail


/**
 * The scripts whose jams the engine may be playing: the one that sounds, until its loop is over, and
 * those sent since, any of which may be heard next. Each knows where its words have gone since it was sent, so that they can be
 * lit, and the first time one is heard it tells which of its lines are new.
 *
 * The jams are known by identity, as the engine knows them.
 */
class SentScripts {
    /**
     * A [jam] made of the text the [trail] began at, [written]. Its [text] is the same line for line, but
     * for the numbers that knobs have changed in it since.
     */
    class Sent(jam: LiveJam, val trail: TextTrail, private val written: String, text: String, internal val asked: Boolean) {
        var jam: LiveJam = jam
            internal set
        internal var text = text
        internal var heard = false

        internal fun places(lines: List<Int>): List<Place> {
            val starts = written.lines().runningFold(0) { at, line -> at + line.length + 1 }
            return lines.map { Place(starts[it], starts[it + 1] - 1, line = true) }
        }
    }

    private var scripts: List<Sent> = emptyList()
    // the text heard last, which the next one is new against
    private var playing: String? = null

    /** Adds the script just sent, and lets go of those sent before the one of [sounding]; of all, while nothing sounds. */
    fun add(next: Sent, sounding: LiveJam?) {
        val since = if (sounding == null) emptyList() else scripts.drop(scripts.indexOfFirst { it.jam === sounding }.coerceAtLeast(0))
        scripts = since.takeLast(MOST_WAITING) + next
    }

    /** The script [jam] was made of, if it is still known. */
    fun of(jam: LiveJam?): Sent? = scripts.firstOrNull { it.jam === jam }

    /** Every jam is now what [change] makes of it. */
    fun turn(change: (LiveJam) -> LiveJam) = scripts.forEach { it.jam = change(it.jam) }

    /** A knob has written its number, so that what was the text [before] is [after] now, and is heard already. */
    fun rewritten(before: String, after: String) {
        val newest = scripts.lastOrNull()?.takeIf { it.text == before } ?: return
        newest.text = after
        if (newest.heard) playing = after
    }

    /**
     * The new lines of [script], which is heard now, in the text its trail began at: once, and none
     * after that. A script compiled again after a knob, which nobody asked for, has none to show.
     */
    fun arrived(script: Sent): List<Place> {
        if (script.heard) return emptyList()
        script.heard = true
        val before = playing
        playing = script.text
        return if (script.asked) script.places(NewLines.of(before, script.text)) else emptyList()
    }

    private companion object {
        /** More than are sent within a loop; a jam that is none of these may sound all the while, and none would be let go of. */
        const val MOST_WAITING = 16
    }
}
