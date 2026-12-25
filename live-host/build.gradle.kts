// Compiles and runs *.live.kts scripts into a LiveJam, with the errors where they are.
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion

plugins {
    kotlin("jvm")
    `java-library`
}

// The embedded compiler is the one the build compiles with, so a script and the code it calls
// are read by the same Kotlin.
val kotlinVersion = project.getKotlinPluginVersion()

dependencies {
    api(project(":live-dsl"))
    implementation("org.jetbrains.kotlin:kotlin-scripting-common:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm-host:$kotlinVersion")
    // what can be written at a place in a script, as a Kotlin notebook asks it
    implementation("org.jetbrains.kotlin:kotlin-scripting-ide-services:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable:$kotlinVersion")
    runtimeOnly("org.jetbrains.kotlin:kotlin-compiler-embeddable:$kotlinVersion")
}
