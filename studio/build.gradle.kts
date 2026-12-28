// The live-coding studio: an editor for *.live.kts, played by the engine in the same JVM, with
// the box's scope and engine diagram beside the code.
plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":live-engine"))
    implementation(project(":live-host"))
    // the editor: a text area that styles ranges of text and draws a gutter per line
    implementation("org.fxmisc.richtext:richtextfx:0.11.8")
}

application {
    mainClass = "io.groovebox.studio.StudioLauncher"
    // The compiler runs in the same JVM as the audio thread. G1's pauses outlast a small output
    // buffer and ZGC's do not (docs/plans/kotlin-live.md), and JavaFX loads its native libraries
    // through System.load, which wants native access granted.
    applicationDefaultJvmArgs = listOf("-XX:+UseZGC", "--enable-native-access=ALL-UNNAMED")
}

// packageApp, the studio for people with no JDK. The Kotlin compiler in it needs modules the box does not:
// it reads the JDK's classes through jrt:/ and jars through jdk.zipfs, and names some of the others in code it
// may never reach. jdk.management is for what a script allocates, java.prefs for the choice of paper.
// A module missing here fails only when it runs, so CI starts what it packaged with --check.
extra["packageName"] = "GrooveboxLive"
extra["packageDescription"] = "Music live-coded in Kotlin, played on the JVM."
extra["packageModules"] = listOf("java.base", "java.desktop", "java.instrument", "java.logging", "java.management",
    "java.prefs", "java.rmi", "java.scripting", "java.xml", "jdk.compiler", "jdk.jfr", "jdk.management",
    "jdk.unsupported", "jdk.zipfs")
apply(from = rootDir.resolve("gradle/package.gradle.kts"))

// Gradle runs a task named on its own in every project that has one, so with the application
// plugin here `./gradlew run` at the root would start the studio beside the box. The root's run
// stays the box's; the studio starts when its run is named by path, `./gradlew :studio:run`.
val studioNamed = gradle.startParameter.taskNames.any { it.trimStart(':').startsWith("studio:") }
tasks.named<JavaExec>("run") {
    onlyIf("the studio starts only from :studio:run") { studioNamed }
    // the engine looks for the box's samples/ in the folder it starts in, as the box does
    workingDir = rootDir
}

// A picture of the studio playing, taken from its scene rather than the screen, into
// build/shots/studio.png at the root: -Pscript=<file> opens that script in place of the disco it starts with
// (an absolute path, or one from the studio folder),
// -Plight shows the code on light paper, -Pcompile runs it through the real compiler (still silent),
// -Ptrack=<name> goes to the code of that track, -Pfold=<name> folds it away, or all with "all",
// -Punroll=<name> hides the notes over it, or over all, -Pturn=<track>/<knob>, or -Pturn=<name> for one made with knob(…), drags that knob a little and holds it, -Pmute=<name> mutes one, -Ppage=<name> turns to
// that page, -Psize=<width>x<height> sizes the window, -Pafter=<ms> plays that long first, and
// -Ptype=<code> types that at the end of the script, with Enter for each \n in it, and shows what the editor offers for it, and
// -Pshot=<name> names the picture.
val shot = sourceSets.create("shot") {
    compileClasspath += sourceSets.main.get().output + configurations.runtimeClasspath.get()
    runtimeClasspath += output + compileClasspath
}

// the shot reads what the studio keeps internal, its arguments, as the studio's own tests do
kotlin.target.compilations.named("shot") {
    associateWith(kotlin.target.compilations.getByName("main"))
}

tasks.register<JavaExec>("studioShot") {
    group = "documentation"
    description = "Takes a picture of the studio on its fakes, silently, into build/shots/studio.png (requires a display)."
    dependsOn(shot.classesTaskName)
    classpath = shot.runtimeClasspath
    mainClass = "io.groovebox.studio.StudioShot"
    jvmArgs("-XX:+UseZGC", "--enable-native-access=ALL-UNNAMED")
    args(rootProject.layout.buildDirectory.file("shots/${providers.gradleProperty("shot").getOrElse("studio")}.png").get().asFile.path)
    providers.gradleProperty("script").orNull?.let { args(file(it).path) }
    if (providers.gradleProperty("light").isPresent) args("--light")
    if (providers.gradleProperty("compile").isPresent) args("--silent")
    providers.gradleProperty("track").orNull?.let { args("--track=$it") }
    providers.gradleProperty("after").orNull?.let { args("--after=$it") }
    providers.gradleProperty("mute").orNull?.let { args("--mute=$it") }
    providers.gradleProperty("page").orNull?.let { args("--page=$it") }
    providers.gradleProperty("size").orNull?.let { args("--size=$it") }
    providers.gradleProperty("fold").orNull?.let { args("--fold=$it") }
    providers.gradleProperty("unroll").orNull?.let { args("--unroll=$it") }
    providers.gradleProperty("turn").orNull?.let { args("--turn=$it") }
    providers.gradleProperty("type").orNull?.let { args("--type=$it") }
}
