// The measurement harness: a script recompiled again and again while the engine plays, and what
// that does to the output device. It is never part of `test` or `build`, which only compile it:
// it opens the audio device and takes minutes. `bench` runs it once, `benchAll` runs it under each
// collector and buffer in a JVM of its own and adds up the pauses; see README.md.
plugins {
    kotlin("jvm")
}

// punkt's script loader stands in for live-host until that is built; its source set is compiled
// only when the settings included punkt, so a build without punkt beside it still works.
val punkt = providers.gradleProperty("punkt").isPresent

dependencies {
    implementation(project(":live-engine"))
    implementation(project(":live-host"))
    if (punkt) implementation("pl.pjagielski:punkt:0.4.0-SNAPSHOT")
}

if (punkt) {
    kotlin.sourceSets.named("main") { kotlin.srcDir("src/punkt/kotlin") }
}

// Not the application plugin: its `run` and `installDist` would run beside the box's whenever
// they are asked for from the root.
fun JavaExec.harness(main: String) {
    group = "bench"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = main
    // scripts/ and the results are found from here
    workingDir = projectDir
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // GC flags and the like for a single run, e.g. -PbenchJvm="-XX:+UseZGC -Xlog:safepoint"
    providers.gradleProperty("benchJvm").orNull?.let { jvmArgs(it.split(' ').filter(String::isNotBlank)) }
}

tasks.register<JavaExec>("bench") {
    description = "Plays DemoJam silently while a script is recompiled; options with --args."
    harness("io.groovebox.bench.BenchKt")
}

tasks.register<JavaExec>("benchAll") {
    description = "Runs the bench under G1 and ZGC at two buffer sizes, each in its own JVM, and sums up."
    harness("io.groovebox.bench.SuiteKt")
}
