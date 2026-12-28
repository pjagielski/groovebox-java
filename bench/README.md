# Bench: scripts and the engine in one JVM

The harness behind the numbers in [the plan](../docs/plans/kotlin-live.md). It plays a jam on the
groovebox engine while a script host recompiles a script again and again in the same JVM, and
reports what that did to the output device: the compile times, the lowest the device's queue
got, the longest block, whether the device fell behind the wall clock (an audible dropout), and,
from `-Xlog:safepoint`, the JVM's pauses. Phase 2 runs it to show the studio brought no dropouts
back.

It plays to the default audio device, silently: the master gain is 0, so everything is rendered
and nothing is heard. It needs a device all the same, which is why it is never part of `test` or
`build`; they only compile it.

## Running it

From the root, with JDK 25:

    ./gradlew -Ppunkt :bench:bench                    # one run, 30 recompiles, about 75 s
    ./gradlew -Ppunkt :bench:bench --args="--buffer TWO_BLOCKS --reloads 10"
    ./gradlew -Ppunkt :bench:bench -PbenchJvm="-XX:+UseZGC -Xlog:safepoint:file=build/zgc.log"
    ./gradlew -Ppunkt :bench:benchAll                 # every configuration below, about 8 min
    ./gradlew -Ppunkt :bench:benchAll --args="--prewarm --only zgc-8,zgc-2"

`-Ppunkt` builds punkt in, from `../punkt` beside the root; `-Ppunkt=<dir>` finds it elsewhere.
Without it the bench is built without punkt and compiles nothing (`--host fake`), which measures
the engine alone.

`benchAll` runs each configuration in a JVM of its own, writes its output and safepoint log to
`bench/build/bench/results` (`results-prewarm` with `--prewarm`), and sums them up in
`report.txt` there. Its own options are `--only <labels>`, `--timeout <s>` and `--out <dir>`.
Everything else goes to each run. A render failure ends that run with a `SUMMARY INVALID`
and its cause. If any child times out, exits with an error or gives no summary, the suite
finishes the other runs and writes the report before failing the Gradle task.

Options of a run:

| Option | Default | |
|---|---|---|
| `--host punkt\|fake\|<class>` | `punkt` when built in, else `fake` | what compiles the script |
| `--engine bench\|<class>` | `bench` | what plays it |
| `--script <file>` | `scripts/punkt.kts` | its `val variant = 0` is changed on each recompile |
| `--buffer EIGHT_BLOCKS\|FOUR_BLOCKS\|TWO_BLOCKS` | `EIGHT_BLOCKS` (93 ms) | the output line's buffer |
| `--reloads N` | 30 | recompiles |
| `--baseline s` | 15 | playing with nothing compiling, before the recompiles |
| `--pause ms` | 1500 | after each recompile |
| `--prewarm` | | the script is evaluated and published before playing starts |
| `--synths live\|raw` | `live` | `Instrument.of` synths that render voice by voice, or `Sounds.resolveSynth`'s that render each note whole |
| `--label name` | `run` | the prefix of every line |

## Hosts and engines

The harness knows the host and the engine only by the contracts of phase 0, `ScriptHost` and
`LiveEngine`, so what it measures is chosen by name:

- `--host punkt` is `PunktScriptHost` (in `src/punkt`, compiled only with `-Ppunkt`): punkt's own
  `executeScript` with one scripting host for the run. It makes a `LiveJam` of the script's notes:
  a `drums` track of the samples and a track for each synth.
- `--engine bench` is `BenchEngine`: DemoJam underneath, so the engine carries a whole jam's load,
  with the script's tracks repeated at DemoJam's tempo to fill the loop. Synths are the box's (`tr808` is `sub`,
  `tb303` is `acid`), one per track, kept from jam to jam.
- Any other name is the class name of an implementation with a public no-argument constructor.
  When live-host and live-engine have real ones, `--host <class> --engine <class> --script
  <a .live.kts>` measures them. A preset for them is one line in `Choices`. The real engine plays
  only the script, not DemoJam, so its script should carry a jam's load itself.

## What it found

### 2026-12-21, the harness outside the build

Windows 11, JDK 25 (IntelliJ's JBR), raw synths, 30 recompiles every two seconds:

- **Compiling in the same process is fine.** With the default 93 ms buffer the device queue
  stayed at 52–55 ms at its lowest, as low as with no compiles at all, under G1 and ZGC alike.
  No dropout.
- **A small buffer needs ZGC.** At 23 ms, G1's pauses (up to 28 ms) are longer than the buffer
  and it drops out even with nothing compiling. ZGC's pauses stay under 2 ms (under 5 ms with a
  512 MB heap).
- **Compile times.** The first compile is 2.5–2.9 s, cold; after that 150–500 ms, about 200 ms
  in the middle. The JVM with the Kotlin compiler in it held about 2.1 GB.
- **Raw synths spike.** A new raw synth's notes were rendered in the audio thread, 115–140 ms for
  a block; eb6b8a0 renders them ahead. Live synths never spiked.

### 2026-12-21, in the build

The same machine, `benchAll` with punkt's host and the bench engine, live synths (the default
now), 30 recompiles every 1.5 s after a 15 s baseline. The lowest queue and the longest block are
over the recompiles, with the baseline's lowest in brackets. The lag is how far the device fell
behind the wall clock: a few ms is jitter, seconds are dropouts.

| Run | Compile first / median / max | Lowest queue | Longest block | Lag | Pauses >1 / >5 ms | Longest pause |
|---|---|---|---|---|---|---|
| g1-8 | 3551 / 211 / 3551 ms | 48.4 (62.9) ms | 21.4 ms | 9.7 ms | 44 / 28 | 15.7 ms, G1 young |
| zgc-8 | 3326 / 246 / 3326 ms | 53.1 (54.4) ms | 14.0 ms | 2.4 ms | 0 / 0 | 0.4 ms |
| g1-2 | 3368 / 195 / 3368 ms | **0.0** (4.4) ms | 17.9 ms | **2353 ms** | 48 / 36 | 12.9 ms, G1 young |
| zgc-2 | 3363 / 209 / 3363 ms | 3.3 (3.7) ms | 12.3 ms | 4.5 ms | 2 / 0 | 2.8 ms |
| g1-2-512m | 3517 / 189 / 3517 ms | **0.0** (3.5) ms | 17.5 ms | **2825 ms** | 96 / 80 | 15.5 ms, G1 young |
| zgc-2-512m | 3216 / 208 / 3216 ms | **0.0** (3.5) ms | 12.4 ms | 15.0 ms | 2 / 0 | 3.3 ms |

zgc-2-512m is from a second run: in the first, the device's frame position jumped by 442 s once,
which the watch now counts as a clock jump and steps over (two in the second run). A second
zgc-2 matched the first (3.2 ms lowest, 8.3 ms lag, longest pause 1.0 ms).

- Nothing changed at eight blocks. Both collectors kept 48 ms or more queued through every
  recompile, and the device never fell behind. G1's pauses (up to 16 ms) fit easily in a 93 ms
  buffer. Under G1 the lowest queue was 14 ms below its baseline, under ZGC about 1 ms.
- At two blocks G1 drops out: young pauses of 13–16 ms against a 23 ms buffer, and the device
  fell more than two seconds behind over the run. ZGC's pauses stayed under 3 ms and it held
  on, with 3 ms to spare.
- ZGC with a 512 MB heap underran once (8 ms, reload 4) with no pause longer than 3.3 ms, so
  the cause was the CPU, not the collector: ZGC's concurrent threads, cycling five times as often
  in the small heap, and the compiler beside the audio thread. Don't cap the heap.
- Compiles: 3.1–3.8 s for the first, cold, then about 200 ms (150–500 ms). A warm-up compile in
  live-host (workstream C) is worth it.
- The longest block, 12–21 ms, is over a two-block buffer's 11.6 ms per block in every run, but
  only briefly and with the queue covering it. It is no worse while compiling than in the
  baseline (7–15 ms there).

### What to launch with

- **ZGC, with no heap cap.** Under G1 a young collection can stop the audio thread for longer
  than a small buffer holds. ZGC's pauses are a millisecond or two whatever the compiler does.
- **The default buffer, eight blocks (93 ms).** It leaves 50 ms or more queued through every
  recompile under either collector. Two blocks (23 ms) is lower latency for playing along, but
  it holds only under ZGC and with little to spare. A studio that wants it should measure here
  first.
