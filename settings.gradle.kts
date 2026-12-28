plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "groovebox-java"

// The box and its engine in Java, and the live-coding studio in Kotlin on the same engine
// (docs/plans/kotlin-live.md). Dependencies run one way: studio → live-host, live-engine, ui →
// live-dsl, core; box → ui → core.
include("core", "ui", "box", "live-dsl", "live-engine", "live-host", "studio")
apply(from = "bench/bench.settings.gradle.kts") // the bench, and punkt for it when -Ppunkt is given
