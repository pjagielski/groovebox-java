// Applied from the root's settings: the bench module, and punkt as an included build when the
// bench is to play through punkt's script loader. punkt is opt-in so that a checkout without it
// beside (a worktree, CI) builds as it is: -Ppunkt alone means ../punkt beside the root, as the
// two are cloned side by side, and -Ppunkt=<dir> names it anywhere else.
include("bench")

providers.gradleProperty("punkt").orNull?.let { given ->
    val dir = if (given.isBlank() || given == "true") settingsDir.resolve("../punkt") else settingsDir.resolve(given)
    require(dir.resolve("build.gradle.kts").isFile) { "-Ppunkt: no punkt build in ${dir.canonicalPath}" }
    includeBuild(dir)
}
