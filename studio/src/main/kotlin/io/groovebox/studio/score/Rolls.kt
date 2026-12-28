package io.groovebox.studio.score

/**
 * Which tracks have their notes drawn in their bands: all of them or none, but for those that were
 * shown or hidden by themselves since. A track that is new to the script is as the most are.
 */
class Rolls(shown: Boolean = true) {
    private val others = mutableSetOf<String>()

    /** Whether the notes are drawn of every track that nothing was said of by itself. */
    var shown: Boolean = shown
        private set

    /** Whether the notes of [track] are drawn. */
    fun shown(track: String): Boolean = shown != (track in others)

    /** Hides the notes of [track], or shows them again. */
    fun toggle(track: String) {
        if (!others.remove(track)) others += track
    }

    /** Shows the notes of every track, or hides them all, whatever was said of any. */
    fun all(shown: Boolean) {
        this.shown = shown
        forget()
    }

    /** Forgets what was said of single tracks, as for another script. */
    fun forget() = others.clear()
}
