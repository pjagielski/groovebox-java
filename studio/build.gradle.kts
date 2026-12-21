// The live-coding studio: an editor for *.live.kts, played by the engine in the same JVM, with
// the box's scope and engine diagram beside the code.
plugins {
    kotlin("jvm")
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":live-engine"))
    implementation(project(":live-host"))
}
