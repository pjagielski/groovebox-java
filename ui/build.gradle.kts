// The JavaFX views the box and the studio share: the knobs and the theme, the scope and the
// engine diagram.
plugins {
    `java-library`
}

@Suppress("UNCHECKED_CAST")
val javafx = rootProject.extra["javafx"] as List<String>

dependencies {
    api(project(":core"))
    javafx.forEach { api(it) }
}
