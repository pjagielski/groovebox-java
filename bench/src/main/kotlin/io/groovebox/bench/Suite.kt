package io.groovebox.bench

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * One configuration of the suite: a label, the output buffer, and the JVM's options. Each is a
 * JVM of its own, since a collector is chosen when the JVM starts.
 */
data class Configuration(val label: String, val buffer: String, val jvm: List<String>)

/**
 * The configurations measured on 2026-12-21: G1 and ZGC at the default buffer (eight blocks,
 * 93 ms) and at two blocks (23 ms), and at two blocks again with a 512 MB heap, which shortens
 * G1's pauses and lengthens ZGC's.
 */
val CONFIGURATIONS = listOf(
    Configuration("g1-8", "EIGHT_BLOCKS", emptyList()),
    Configuration("zgc-8", "EIGHT_BLOCKS", listOf("-XX:+UseZGC")),
    Configuration("g1-2", "TWO_BLOCKS", emptyList()),
    Configuration("zgc-2", "TWO_BLOCKS", listOf("-XX:+UseZGC")),
    Configuration("g1-2-512m", "TWO_BLOCKS", listOf("-Xmx512m")),
    Configuration("zgc-2-512m", "TWO_BLOCKS", listOf("-XX:+UseZGC", "-Xmx512m")),
)

/**
 * Runs the bench once for each of [CONFIGURATIONS], one after the other, each in a JVM of its own
 * with its safepoints logged, and writes each run's output and log and a `report.txt` of every
 * run's summary and pauses into the results folder: `build/bench/results`, or
 * `build/bench/results-prewarm` with `--prewarm`, or `--out <dir>`.
 *
 * `--only g1-8,zgc-8` runs some of them, `--timeout <s>` bounds each (400 s), and every other
 * argument goes to each run as it is (`--host`, `--engine`, `--reloads`, `--prewarm`, ...).
 */
fun main(args: Array<String>) {
    runSuite(args, ::runChild)
}

// A child killed at the deadline has no exit code of its own.
private fun runChild(command: List<String>, output: File, timeout: Long): Int? {
    val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output).start()
    if (process.waitFor(timeout, TimeUnit.SECONDS)) return process.exitValue()
    process.destroyForcibly().waitFor()
    return null
}

internal fun runSuite(args: Array<String>, run: (List<String>, File, Long) -> Int?) {
    val own = mutableMapOf<String, String>()
    val passed = mutableListOf<String>()
    var i = 0
    while (i < args.size) {
        if (args[i] in setOf("--out", "--only", "--timeout")) {
            own[args[i]] = args.getOrNull(i + 1) ?: throw IllegalArgumentException("${args[i]} needs a value")
            i += 2
        } else {
            passed += args[i++]
        }
    }
    val out = File(own["--out"] ?: if ("--prewarm" in passed) "build/bench/results-prewarm" else "build/bench/results")
    val only = own["--only"]?.split(',')?.toSet()
    val timeout = own["--timeout"]?.toLong() ?: 400
    out.mkdirs()

    // the children run on this JVM with this classpath, so they measure exactly what was built
    val java = File(System.getProperty("java.home"), "bin/java").path
    val classpath = System.getProperty("java.class.path")
    val report = mutableListOf<String>()
    val failed = mutableListOf<String>()
    fun record(line: String) {
        println(line)
        report += line
    }

    for (config in CONFIGURATIONS.filter { only == null || it.label in only }) {
        val log = File(out, "${config.label}-safepoint.log")
        val output = File(out, "${config.label}.txt")
        // relative where it can be, since a drive letter's colon would end -Xlog's file name
        val logPath = runCatching { log.absoluteFile.relativeTo(File("").absoluteFile).path }.getOrDefault(log.path)
        val command = listOf(java, "--enable-native-access=ALL-UNNAMED") + config.jvm +
            listOf("-Xlog:safepoint:file=$logPath", "-cp", classpath, "io.groovebox.bench.BenchKt",
                "--label", config.label, "--buffer", config.buffer) + passed
        val exit = run(command, output, timeout)
        val prefix = "[${config.label}] "
        // each line has the seconds since the start between its label and what it says, see benchLine
        val summary = output.readLines().lastOrNull {
            it.startsWith(prefix) && it.removePrefix(prefix).substringAfter("s ").startsWith("SUMMARY ")
        }
        val problem = when {
            exit == null -> "timed out after $timeout s"
            exit != 0 -> "exit code $exit"
            summary == null -> "no summary"
            else -> null
        }
        if (problem != null) {
            failed += config.label
            record("$prefix$problem, see ${output.path}")
        }
        val pauses = if (log.isFile) "[${config.label}] ${Pauses.of(log)}" else "[${config.label}] no safepoint log"
        if (summary != null) record(summary)
        record(pauses)
    }
    File(out, "report.txt").writeText(report.joinToString("\n", postfix = "\n"))
    check(failed.isEmpty()) { "Failed runs: ${failed.joinToString()}, see ${out.resolve("report.txt")}" }
    println("ALL DONE, in ${out.path}")
}
