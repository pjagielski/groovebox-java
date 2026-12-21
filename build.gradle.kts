plugins {
    kotlin("jvm") version "2.3.0" apply false
}

// JavaFX is not part of the JDK. Its artifacts are per platform, and Gradle does not resolve the
// Maven profiles openjfx picks its classifier with, hence the modules listed with a classifier.
val javafxVersion = "25.0.4"
val javafxPlatform = System.getProperty("os.name").lowercase().let { os ->
    val arm = System.getProperty("os.arch").contains("aarch64")
    when {
        os.contains("win") -> "win"
        os.contains("mac") -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}
extra["javafx"] = listOf("base", "graphics", "controls").map {
    "org.openjfx:javafx-$it:$javafxVersion:$javafxPlatform"
}

// What every module shares: the group and version, Java 25, JUnit, and native access for the
// tests, since a test may bring JavaFX up and JavaFX loads its libraries through System.load.
subprojects {
    group = "io.groovebox"
    version = "0.1.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }

    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion = JavaLanguageVersion.of(25)
            }
        }
        dependencies {
            "testImplementation"("org.junit.jupiter:junit-jupiter:5.11.4")
            "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
        }
        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            jvmArgs("--enable-native-access=ALL-UNNAMED")
        }
        // the jars land side by side in the box's lib folder, so each says whose it is
        extensions.configure<BasePluginExtension> {
            archivesName = "groovebox-" + project.name
        }
    }
}
