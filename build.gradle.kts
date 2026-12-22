plugins {
    application
}

group = "io.groovebox"
version = "0.1.1-SNAPSHOT"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// JavaFX is not part of the JDK. Its artifacts are per platform, and Gradle does not resolve the
// Maven profiles openjfx picks its classifier with, hence the modules listed with a classifier.
val javafxVersion = "25.0.4"
val javafxPlatform = System.getProperty("os.name").lowercase().let { os ->
    val arm = System.getProperty("os.arch").contains("aarch64")
    when {
        os.contains("win") -> "win"
        os.contains("mac") -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}

dependencies {
    implementation("org.snakeyaml:snakeyaml-engine:3.1.1")
    listOf("base", "graphics", "controls").forEach {
        implementation("org.openjfx:javafx-$it:$javafxVersion:$javafxPlatform")
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "io.groovebox.app.GrooveboxLauncher"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

// The box for people with no JDK: jpackage puts the jars of installDist and a Java runtime in
// one application that starts with a double click. It builds only for the system it runs on,
// so CI runs it once on each. -PpackageType picks the kind: app-image (a folder, the default),
// or an installer such as dmg or deb.
tasks.register<Exec>("packageApp") {
    group = "distribution"
    description = "Packages the box with a Java runtime into build/package (jpackage, for this system only)."
    dependsOn(tasks.installDist)
    val jdk = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
        .get().metadata.installationPath
    val windows = System.getProperty("os.name").lowercase().contains("win")
    val jpackage = jdk.file("bin/jpackage" + if (windows) ".exe" else "").asFile.path
    val lib = layout.buildDirectory.dir("install/groovebox-java/lib").get().asFile
    val out = layout.buildDirectory.dir("package").get().asFile
    // jpackage wants a plain number for a version, so a snapshot ships as the release it leads to.
    // On macOS the bundle version may not start with zero and has at most three numbers, so until
    // a 1.0 a version 0.x.y goes in there as 1.x.y; only the bundle's own metadata shows it.
    val plain = version.toString().substringBefore("-")
    val mac = System.getProperty("os.name").lowercase().contains("mac")
    val release = if (mac && plain.startsWith("0.")) "1." + plain.removePrefix("0.") else plain
    doFirst { delete(out) }
    commandLine(jpackage,
        "--type", providers.gradleProperty("packageType").getOrElse("app-image"),
        "--name", "Groovebox", "--app-version", release,
        "--description", "A groovebox in plain Java: JavaFX for the box, every sound synthesized in code.",
        "--vendor", "groovebox", "--input", lib.path, "--main-jar", "groovebox-java-$version.jar",
        "--main-class", application.mainClass.get(),
        "--java-options", "--enable-native-access=ALL-UNNAMED",
        // what jdeps finds in the jars, and what JavaFX reaches by reflection, where jdeps cannot
        // see: the whole JDK would make the runtime four times the size
        "--add-modules", "java.base,java.desktop,java.logging,jdk.jfr,jdk.unsupported",
        "--jlink-options", "--strip-debug --no-man-pages --no-header-files --strip-native-commands --compress=zip-6",
        "--dest", out.path)
}

// Real skin gestures need a display, but no audio device. Keep them explicitly runnable so
// the offline suite remains usable on hosts without a window system.
val uiTest = sourceSets.create("uiTest") {
    compileClasspath += sourceSets.main.get().output + configurations.runtimeClasspath.get()
    runtimeClasspath += output + compileClasspath
}

tasks.register<JavaExec>("uiGestureTest") {
    group = "verification"
    description = "Checks effect-slider mouse gestures against the real JavaFX skin (requires a display)."
    dependsOn(uiTest.classesTaskName)
    classpath = uiTest.runtimeClasspath
    mainClass.set("io.groovebox.app.StripGestureLauncher")
}

// The film of the box in the README. It takes over the screen and, unless -Psilent is given,
// plays out loud, so nothing depends on it.
val reel = sourceSets.create("reel") {
    compileClasspath += sourceSets.main.get().output + configurations.runtimeClasspath.get()
    runtimeClasspath += output + compileClasspath
}

tasks.register<JavaExec>("demoReel") {
    group = "documentation"
    description = "Films the box playing its demos into build/reel/demo.mp4 (requires a display, audio and ffmpeg)."
    dependsOn(reel.classesTaskName)
    classpath = reel.runtimeClasspath
    mainClass.set("io.groovebox.app.DemoReel")
    if (project.hasProperty("silent")) {
        args("--silent")
    }
    // a saved session in place of the demo of the same name: -PhipHop=<file> -Pdancehall=<file>
    listOf("hipHop" to "--hip-hop", "dancehall" to "--dancehall").forEach { (property, option) ->
        if (project.hasProperty(property)) {
            args(option, project.property(property).toString())
        }
    }
}

// The film in the README now: takes recorded in an invisible window through a silent audio line
// (src/film), then cut and captioned by ffmpeg. The opening ten seconds, engine.mkv and live.mkv
// with their WAV files, came from code that was not kept, so they have to be in the takes folder
// already. The folder is build/takes unless -Ptakes=<folder> says otherwise.
val film = sourceSets.create("film") {
    compileClasspath += sourceSets.main.get().output + configurations.runtimeClasspath.get()
    runtimeClasspath += output + compileClasspath
}
val takes = file(providers.gradleProperty("takes").getOrElse("build/takes"))

tasks.register<JavaExec>("filmTake") {
    group = "documentation"
    description = "Records a take of the README film, -Ptake=LeadJam or Return, without sound (requires a display and ffmpeg)."
    dependsOn(film.classesTaskName)
    classpath = film.runtimeClasspath
    mainClass.set("io.groovebox.app.FilmTake")
    args(providers.gradleProperty("take").getOrElse("LeadJam"), takes.path)
}

tasks.register<JavaExec>("readmeShots") {
    group = "documentation"
    description = "Takes the drum, synth and loop pictures for the README into build/shots, without sound (requires a display)."
    dependsOn(film.classesTaskName)
    classpath = film.runtimeClasspath
    mainClass.set("io.groovebox.app.ReadmeShots")
    args(layout.buildDirectory.dir("shots").get().asFile.path)
}

val filmGif = tasks.register<Exec>("filmGif") {
    group = "documentation"
    description = "Makes demo.gif, the silent loop in the README, from the cut demo.mp4 (requires ffmpeg)."
    workingDir = takes
    // one two-second shot from each scene, in the order of the film
    val shots = listOf(0, 121, 370, 547, 705, 790, 975, 1130, 1244, 1445, 1771, 1901, 2101, 2171)
        .joinToString("+") { "between(n,$it,${it + 59})" }
    commandLine("ffmpeg", "-v", "error", "-y", "-i", "demo.mp4", "-filter_complex_threads", "2", "-filter_complex",
        "[0:v]select='$shots',setpts=N/(30*TB),fps=12,scale=896:-2:flags=lanczos,split[a][b];" +
            "[a]palettegen=max_colors=224:stats_mode=diff[p];" +
            "[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle[gif]",
        "-map", "[gif]", "-loop", "0", "demo.gif")
}

tasks.register<Exec>("filmCut") {
    group = "documentation"
    description = "Cuts the takes into demo.mp4 by src/film/cut/demo.ffscript, then makes demo.gif (requires ffmpeg)."
    workingDir = takes
    // the order of the inputs is the order the script numbers them in: [0:v] to [7:a]
    commandLine("ffmpeg", "-v", "error", "-y",
        "-ss", "18", "-t", "4", "-i", "engine.mkv", "-ss", "18", "-t", "4", "-i", "engine.wav",
        "-t", "6", "-i", "live.mkv", "-t", "6", "-i", "live.wav",
        "-i", "LeadJam.mkv", "-i", "LeadJam.wav", "-i", "Return.mkv", "-i", "Return.wav",
        "-filter_complex_threads", "3", "-filter_complex_script", file("src/film/cut/demo.ffscript").path,
        "-map", "[film]", "-map", "[sound]", "-c:v", "libx264", "-preset", "veryfast", "-crf", "15",
        "-threads", "5", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "224k", "-movflags", "+faststart",
        "demo.mp4")
    finalizedBy(filmGif)
}

tasks.register<Exec>("filmShort") {
    group = "documentation"
    description = "Cuts demo-short.mp4, thirty seconds from the drop for posts, out of the cut demo.mp4 (requires ffmpeg)."
    workingDir = takes
    // film frames, each cut on a bar line so the music runs on: the Disco drop, its high-pass
    // and two bars of its low-pass, two bars of the 303, then the talkbox to the end
    val shots = listOf(780 to 1080, 1440 to 1506, 1768 to 2291)
    val parts = shots.mapIndexed { i, (from, to) ->
        val seconds = (to - from) / 30.0
        "[0:v]trim=start_frame=$from:end_frame=$to,setpts=PTS-STARTPTS[v$i];" +
            "[0:a]atrim=start=${from / 30.0}:end=${to / 30.0},asetpts=PTS-STARTPTS," +
            "afade=t=in:d=0.005,afade=t=out:st=${seconds - 0.01}:d=0.01[a$i]"
    }
    val joined = shots.indices.joinToString("") { "[v$it][a$it]" } + "concat=n=${shots.size}:v=1:a=1[v][a]"
    commandLine("ffmpeg", "-v", "error", "-y", "-i", "demo.mp4",
        "-filter_complex", (parts + joined).joinToString(";"),
        "-map", "[v]", "-map", "[a]", "-c:v", "libx264", "-preset", "slow", "-crf", "18",
        "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", "demo-short.mp4")
}

// JavaFX loads its native libraries (windows, graphics) through System.load. Since JDK 24 that
// warns on every start unless native access is granted, and a later release will refuse it
// outright, so every task that may bring JavaFX up grants it.
tasks.withType<JavaExec>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
