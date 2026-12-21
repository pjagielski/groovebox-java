plugins {
    kotlin("jvm") version "2.3.0"
    application
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("pl.pjagielski:punkt:0.4.0-SNAPSHOT")
    implementation("io.groovebox:groovebox-java:0.1.0-SNAPSHOT")
}

kotlin {
    jvmToolchain(25)
}

application {
    mainClass = "bench.MainKt"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
