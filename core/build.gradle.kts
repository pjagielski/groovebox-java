// The engine and the jam without a window: model, audio, synth, livecode, midi and session.
// Plain Java, so everything here is tested offline, with no window and no audio device.
plugins {
    `java-library`
}

dependencies {
    implementation("org.snakeyaml:snakeyaml-engine:3.1.1")
}
