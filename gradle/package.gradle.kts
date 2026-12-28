// An application for people with no JDK: jpackage puts the jars of installDist and a Java runtime in
// one application that starts with a double click, in build/package at the root. It builds only for the
// system it runs on, so CI runs it once on each. -PpackageType picks the kind: app-image (a folder, the
// default), or an installer such as dmg or deb.
//
// The box and the studio both apply this, after saying what they are in extra properties: packageName,
// packageDescription, and packageModules, the modules of the runtime. Those are what jdeps finds in the
// jars and what is reached by reflection, where jdeps cannot see: the whole JDK would make the runtime
// four times the size. The main class and the JVM's options are those of the start script.
val app = extensions.getByType<JavaApplication>()
val title = extra["packageName"].toString()
val about = extra["packageDescription"].toString()
val modules = (extra["packageModules"] as List<*>).joinToString(",")

tasks.register<Exec>("packageApp") {
    group = "distribution"
    description = "Packages $title with a Java runtime into build/package (jpackage, for this system only)."
    dependsOn("installDist")
    val jdk = project.extensions.getByType<JavaToolchainService>()
        .launcherFor { languageVersion = JavaLanguageVersion.of(25) }.get().metadata.installationPath
    val system = System.getProperty("os.name").lowercase()
    val jpackage = jdk.file("bin/jpackage" + if (system.contains("win")) ".exe" else "").asFile.path
    val lib = layout.buildDirectory.dir("install/${app.applicationName}/lib").get().asFile
    val out = rootProject.layout.buildDirectory.get().asFile.resolve("package")
    // jpackage wants a plain number for a version, so a snapshot ships as the release it leads to.
    // On macOS the bundle version may not start with zero and has at most three numbers, so until
    // a 1.0 a version 0.x.y goes in there as 1.x.y; only the bundle's own metadata shows it.
    val plain = version.toString().substringBefore("-")
    val release = if (system.contains("mac") && plain.startsWith("0.")) "1." + plain.removePrefix("0.") else plain
    // the two applications share the folder, so each clears away only what is its own
    doFirst {
        delete(out.resolve(title), out.resolve("$title.app"))
        delete(fileTree(out) { include("$title-*", "${title.lowercase()}_*") })
    }
    commandLine(listOf(jpackage,
        "--type", providers.gradleProperty("packageType").getOrElse("app-image"),
        "--name", title, "--app-version", release, "--description", about,
        "--vendor", "groovebox", "--input", lib.path,
        "--main-jar", tasks.named<Jar>("jar").get().archiveFileName.get(),
        "--main-class", app.mainClass.get()) +
        app.applicationDefaultJvmArgs.flatMap { listOf("--java-options", it) } +
        listOf("--add-modules", modules,
            "--jlink-options", "--strip-debug --no-man-pages --no-header-files --strip-native-commands --compress=zip-6",
            "--dest", out.path))
}
