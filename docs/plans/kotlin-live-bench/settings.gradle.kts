rootProject.name = "punkt-groovebox-bench"

// both projects as they are on disk, so the measurement runs against the current code:
// this folder is docs/plans/kotlin-live-bench in groovebox-java, and punkt is cloned beside it
includeBuild("../../..")
includeBuild("../../../../punkt")
