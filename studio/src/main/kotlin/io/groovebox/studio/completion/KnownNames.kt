package io.groovebox.studio.completion

import io.groovebox.live.engine.DrumNames
import io.groovebox.live.engine.EffectNames
import io.groovebox.live.engine.Recordings
import io.groovebox.live.engine.SynthNames
import io.groovebox.live.engine.SynthParamNames


/** The names the engine knows for what a string of a script names, among them the recordings in the script's folders. */
class KnownNames(private val recordings: Recordings = Recordings()) {
    /** The names [named] may have in a script that takes recordings from [folders]. */
    fun of(named: Named, folders: List<String>): List<String> = when (named) {
        Named.Synth -> SynthNames.known()
        Named.Sample -> (DrumNames.names() + shelves(folders).flatMap { it.sampleNames }).distinct()
        Named.Loop -> shelves(folders).flatMap { it.loopNames }.distinct()
        Named.SynthParam -> SynthParamNames.known()
        Named.Effect -> EffectNames.known()
        is Named.EffectParam -> EffectNames.params(named.effect)
    }

    // each on its own: a folder that is not there takes no names from the others
    private fun shelves(folders: List<String>) = (folders.map { listOf(it) } + listOf(emptyList())).mapNotNull { runCatching { recordings.of(it) }.getOrNull() }
}
