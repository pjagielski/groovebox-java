package io.groovebox.studio.script

import io.groovebox.live.source.Place


/**
 * Where the places of a text have gone as it was edited since. A script is typed in while the jam
 * of an earlier evaluation plays, and its notes know where they were written then; the trail says
 * where that is now.
 *
 * A word that was edited itself is gone, as what sounds is no longer what is written there. A
 * whole line stays through an edit inside it: it is still the line that plays.
 */
class TextTrail {
    private data class Edit(val at: Int, val removed: Int, val inserted: Int)

    private class Followed(var place: Place?, var edits: Int)

    private val edits = mutableListOf<Edit>()
    private val followed = HashMap<Place, Followed>()

    /** [inserted] characters took the place of the [removed] ones at [at]. */
    fun edited(at: Int, removed: Int, inserted: Int) {
        edits += Edit(at, removed, inserted)
    }

    /** Where [place], of the text the trail began at, is now, or null if it was edited away. */
    fun now(place: Place): Place? {
        // each place catches up with the edits when it is asked for, and never does one twice
        val found = followed.getOrPut(place) { Followed(place, 0) }
        while (found.edits < edits.size) found.place = found.place?.let { moved(it, edits[found.edits]) }.also { found.edits++ }
        return found.place
    }

    private fun moved(place: Place, edit: Edit): Place? {
        val by = edit.inserted - edit.removed
        val end = edit.at + edit.removed
        return when {
            end <= place.start -> place.copy(start = place.start + by, end = place.end + by)
            edit.at >= place.end -> place
            place.line && edit.at >= place.start && end <= place.end && place.end + by > place.start -> place.copy(end = place.end + by)
            else -> null
        }
    }
}
