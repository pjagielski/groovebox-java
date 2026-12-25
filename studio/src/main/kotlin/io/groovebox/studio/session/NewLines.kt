package io.groovebox.studio.session

/**
 * Which lines of a script are new against the one played before it, to light them as they come in.
 * Blank lines and the space around a line count for nothing, as nothing of them is heard.
 */
object NewLines {
    // two scripts this unlike are not worth the memory it takes to compare them line by line
    private const val MOST = 4_000_000L

    /**
     * The lines of [after] that are not in [before], counted from 0. Where lines were only taken out
     * they are the ones left on either side, as what is gone cannot be lit. All of them are new when
     * most are, or it would be the few brackets the two have in common that stood out; and all are
     * given when none is, as the script was still sent and came in.
     */
    fun of(before: String?, after: String): List<Int> {
        val lines = code(after)
        val all = lines.map { it.index }
        val new = if (before == null) emptySet() else changed(code(before).map { it.value }, lines.map { it.value })
        return if (new.isEmpty() || new.size * 2 > lines.size) all else new.sorted().map { all[it] }
    }

    private fun code(text: String) = text.lines().map { it.trim() }.withIndex().filter { it.value.isNotEmpty() }

    private fun changed(old: List<String>, new: List<String>): Set<Int> {
        if (old.size.toLong() * new.size > MOST) return new.indices.toSet()
        // the most lines the two have in common, in order, from each line of the one and the other on
        val common = Array(old.size + 1) { IntArray(new.size + 1) }
        for (i in old.indices.reversed()) for (j in new.indices.reversed()) {
            common[i][j] = if (old[i] == new[j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
        }
        val changed = mutableSetOf<Int>()
        var i = 0
        var j = 0
        while (i < old.size || j < new.size) {
            if (i < old.size && j < new.size && old[i] == new[j]) {
                i++
                j++
                continue
            }
            val gone = i
            val added = j
            while ((i < old.size || j < new.size) && !(i < old.size && j < new.size && old[i] == new[j])) {
                if (j < new.size && (i == old.size || common[i][j + 1] >= common[i + 1][j])) changed += j++ else i++
            }
            if (i > gone && j == added) changed += listOf(j - 1, j).filter { it in new.indices }
        }
        return changed
    }
}
