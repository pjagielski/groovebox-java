# Bench: Kotlin scripts and the engine in one JVM

The harness behind the numbers in [kotlin-live.md](../kotlin-live.md). It plays DemoJam on the
groovebox engine (master gain 0, so silent, but everything rendered) while punkt's
`executeScript` recompiles [live.kts](live.kts) again and again in the same JVM, and reports the
compile times, the lowest the output device's queue got, the longest block, and whether the
device fell behind.

Needs JDK 25 and punkt cloned beside groovebox-java. From this folder:

    ../../../gradlew -p . installDist
    JAVA_HOME=<jdk 25> bash run-all.sh        # raw synths, the script first loaded while playing
    JAVA_HOME=<jdk 25> bash run-prewarm.sh    # the script loaded before playback starts
    bash pauses.sh                            # the JVM's pauses, from the safepoint logs

Options of the harness: `--buffer EIGHT_BLOCKS|FOUR_BLOCKS|TWO_BLOCKS`, `--reloads N`,
`--baseline seconds`, `--pause ms`, `--prewarm`, and `--live` for the box's live synths
(`Instrument.of`) instead of the raw ones. GC flags go in `JAVA_OPTS`.

It plays to the real default audio device, silently. Workstream E of the plan moves it into the
build.
