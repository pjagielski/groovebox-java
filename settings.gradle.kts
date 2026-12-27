plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "groovebox-java"

// The engine and the jam, the views, and the box. Dependencies run one way: box → ui → core.
include("core", "ui", "box")
