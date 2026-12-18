plugins {
    application
}

group = "io.groovebox"
version = "0.1.0-SNAPSHOT"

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

// JavaFX loads its native libraries (windows, graphics) through System.load. Since JDK 24 that
// warns on every start unless native access is granted, and a later release will refuse it
// outright, so every task that may bring JavaFX up grants it.
tasks.withType<JavaExec>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
