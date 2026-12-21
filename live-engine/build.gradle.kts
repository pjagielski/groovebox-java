// Plays a LiveJam on the groovebox engine: DSL notes and params become the engine's jam.
plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":live-dsl"))
    api(project(":core"))
}
