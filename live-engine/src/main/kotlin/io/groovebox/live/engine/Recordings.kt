package io.groovebox.live.engine

import io.groovebox.audio.AudioEngine
import io.groovebox.audio.Sample
import io.groovebox.audio.WavSampleLoader
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.sound.sampled.UnsupportedAudioFileException
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/**
 * A sound file a script can name, as it was when it was last looked at: a file saved over is another
 * recording. A loop knows how many [beats] of music it holds, by its file's name, and a sample has
 * none. Two of the same file are equal, and the audio is read once for each sample rate.
 */
data class Recording(val path: Path, private val saved: FileTime, val beats: Int? = null) {
    // the two ears, read when first asked for
    private val audio = ConcurrentHashMap<Int, Array<FloatArray>>()

    /** The left and the right of the recording at [sampleRate]: the same array twice for one in mono. */
    fun audio(sampleRate: Int = AudioEngine.DEFAULT_SAMPLE_RATE): Array<FloatArray> = audio.computeIfAbsent(sampleRate) {
        try {
            val sample: Sample = WavSampleLoader.load(path, sampleRate)
            if (sample.stereo()) sample.copyStereo() else sample.copyMono().let { arrayOf(it, it) }
        } catch (unread: IOException) {
            throw IllegalArgumentException("Cannot read $path: ${unread.message}", unread)
        } catch (unknown: UnsupportedAudioFileException) {
            throw IllegalArgumentException("$path is not a sound file Java can read", unknown)
        }
    }
}

/**
 * The recordings in the folders a script names with `sounds("…")`, laid out as punkt's are: one-shots
 * in `samples`, each called by its file's name, and loops in `loops`, whose files say how fast and how
 * long they are, `122_16_mk-vox-A.wav` being 16 beats recorded at 122 BPM and called `mk-vox-A`. A
 * folder is looked through on every evaluation, so a file dropped into it is there on the next one;
 * what was read from a file is kept.
 *
 * Folders are found from [home], where the studio was started. Its own `samples` and `loops` count
 * too, after the script's.
 */
class Recordings(private val home: Path = Path.of("")) {
    private val read = ConcurrentHashMap<Recording, Recording>()

    /** What the folders [named] by a script hold now, the first to have a name keeping it. */
    fun of(named: List<String>): Shelf {
        val folders = named.map { folder ->
            home.resolve(folder).also {
                require(Files.isDirectory(it)) { "There is no folder ${it.toAbsolutePath().normalize()} to take sounds from" }
            }
        }
        return Shelf(folders.asReversed().fold(emptyMap()) { all, it -> all + samples(it) }, samples(home),
            (listOf(home) + folders.asReversed()).fold(emptyMap()) { all, it -> all + loops(it) })
    }

    private fun samples(folder: Path): Map<String, Recording> =
        files(folder.resolve("samples")).associate { it.nameWithoutExtension.lowercase(Locale.ROOT) to recording(it) }

    private fun loops(folder: Path): Map<String, Recording> = files(folder.resolve("loops")).mapNotNull { file ->
        LOOP.matchEntire(file.nameWithoutExtension)?.destructured?.let { (_, beats, name) ->
            beats.toInt().takeIf { it > 0 }?.let { name.lowercase(Locale.ROOT) to recording(file, it) }
        }
    }.toMap()

    private fun files(folder: Path): List<Path> =
        if (!Files.isDirectory(folder)) emptyList()
        else Files.list(folder).use { files ->
            files.filter { Files.isRegularFile(it) && it.extension.lowercase(Locale.ROOT) in KINDS }.sorted().toList()
        }

    private fun recording(file: Path, beats: Int? = null): Recording {
        val path = file.toAbsolutePath().normalize()
        val found = Recording(path, Files.getLastModifiedTime(path), beats)
        return read.putIfAbsent(found, found) ?: found
    }

    /** The recordings a script can name: [samples] of its own folders, those at [home], and [loops]. */
    class Shelf internal constructor(
        private val samples: Map<String, Recording>, private val home: Map<String, Recording>, private val loops: Map<String, Recording>,
    ) {
        /** The names of the one-shots there are files for, in order. */
        val sampleNames: List<String> get() = (samples.keys + home.keys).sorted()

        /** The names of the loops, in order. */
        val loopNames: List<String> get() = loops.keys.sorted()

        /**
         * The file the sample [name] is played from, or null for one the kit plays: a file in the
         * script's folders comes before a drum of that name, and one at home after it, as the kit
         * there has it already.
         */
        fun sample(name: String): Recording? {
            val key = name.lowercase(Locale.ROOT)
            samples[key]?.let { return it }
            if (DrumNames.isDrum(name)) return null
            return home[key] ?: throw IllegalArgumentException(
                "Unknown sample \"$name\", expected one of ${(samples.keys + home.keys).sorted() + DrumNames.known()}")
        }

        /** The file of the loop [name]; an unknown name fails with the names there are. */
        fun loop(name: String): Recording = loops[name.lowercase(Locale.ROOT)] ?: throw IllegalArgumentException(
            "Unknown loop \"$name\", expected one of ${loops.keys.sorted()}: a loop is a file <bpm>_<beats>_<name>.wav " +
                "in the folder loops of one named with sounds(\"…\")")
    }

    private companion object {
        val KINDS = setOf("wav", "aif", "aiff")
        val LOOP = Regex("""(\d+)_(\d+)_(.+)""")
    }
}
