// The live-coding language: notes, patterns, scales, params and effects as Kotlin data, ported
// from punkt. It knows nothing of the engine that plays it or the compiler that runs it; of core
// it takes only the mini-notation, so a pattern in a string means in the studio what it means in
// the box.
plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    implementation(project(":core"))
}
