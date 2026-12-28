// Compiles and runs *.live.kts scripts into a LiveJam, with the errors where they are.
plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":live-dsl"))
}
