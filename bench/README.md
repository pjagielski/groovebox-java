# Bench: scripts and the engine in one JVM

The harness behind the numbers in [the plan](../docs/plans/kotlin-live.md). It plays a jam on the
groovebox engine while a script host recompiles a script again and again in the same JVM, and
reports what that did to the output device: the compile times, the lowest the device's queue
got, the longest block, whether the device fell behind the wall clock (an audible dropout), and,
from `-Xlog:safepoint`, the JVM's pauses. It is how a change shows that it brought no dropouts back.

It plays to the default audio device, silently: the master gain is 0, so everything is rendered
and nothing is heard. It needs a device all the same, which is why it is never part of `test` or
`build`; they only compile it.

## Running it

From the root, with JDK 25:

    ./gradlew :bench:benchAll --args="--prewarm --only zgc-8"   # as the studio is launched, 80 s
    ./gradlew :bench:benchAll --args="--prewarm"                # every configuration below, about 8 min
    ./gradlew :bench:bench --args="--prewarm --buffer TWO_BLOCKS --reloads 10"
    ./gradlew :bench:bench -PbenchJvm="-XX:+UseZGC -Xlog:safepoint:file=build/zgc.log"
    ./gradlew -Ppunkt :bench:bench --args="--host punkt"        # punkt's compiler, as first measured

A run measures the studio's own compiler and engine unless it is told otherwise. Give it
`--prewarm`: the live engine plays the script alone, so before the first recompile there is nothing
to take a baseline of. `--host fake --engine bench` compiles nothing, which measures the engine
alone. `-Ppunkt` builds punkt in, from `../punkt` beside the root; `-Ppunkt=<dir>` finds it elsewhere.

`benchAll` runs each configuration in a JVM of its own, writes its output and safepoint log to
`bench/build/bench/results` (`results-prewarm` with `--prewarm`), and sums them up in
`report.txt` there. Its own options are `--only <labels>`, `--timeout <s>` and `--out <dir>`.
Everything else goes to each run. A render failure ends that run with a `SUMMARY INVALID`
and its cause. If any child times out, exits with an error or gives no summary, the suite
finishes the other runs and writes the report before failing the Gradle task.

Options of a run:

| Option | Default | |
|---|---|---|
| `--host live\|punkt\|fake\|<class>` | `live` | what compiles the script |
| `--engine live\|bench\|<class>` | `live` with the live host, else `bench` | what plays it |
| `--script <file>` | `scripts/live.live.kts`, or `scripts/punkt.kts` | its `val variant = 0` is changed on each recompile |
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

- `--host live` is the studio's `KotlinScriptHost` and `--engine live` its `GrooveboxLiveEngine`,
  at a master gain of 0. Its script, `scripts/live.live.kts`, is heavier than any of the examples:
  a kit, a pad of seven saws a note, a bass, an acid line on an LFO, a lead and a piano, with
  echoes and reverbs of their own. Each recompile changes notes of a live synth, notes that are
  rendered whole and a knob.
- `--host punkt` is `PunktScriptHost` (in `src/punkt`, compiled only with `-Ppunkt`): punkt's own
  `executeScript` with one scripting host for the run. It makes a `LiveJam` of the script's notes:
  a `drums` track of the samples and a track for each synth.
- `--engine bench` is `BenchEngine`: DemoJam underneath, so the engine carries a whole jam's load,
  with the script's tracks repeated at DemoJam's tempo to fill the loop. Synths are the box's (`tr808` is `sub`,
  `tb303` is `acid`), one per track, kept from jam to jam.
- Any other name is the class name of an implementation with a public no-argument constructor.

## What it found

### 2026-12-22, the studio's own compiler and engine

The same machine, Temurin 25, the live preset with `--prewarm`, 30 recompiles every 1.5 s after a
15 s baseline. No run dropped out.

| Run | Compile first / median / max | Lowest queue | Longest block | Lag | Pauses >1 / >5 ms | Longest pause |
|---|---|---|---|---|---|---|
| zgc-8, as the studio runs | 605 / 230 / 605 ms | 62.9 (62.9) ms | 9.9 ms | 1.1 ms | 0 / 0 | 0.3 ms |
| g1-8 | 559 / 219 / 559 ms | 45.6 (62.9) ms | 23.9 ms | 7.4 ms | 55 / 47 | 20.4 ms, G1 young |
| zgc-2 | 567 / 242 / 567 ms | 11.2 (13.2) ms | 10.7 ms | 6.0 ms | 0 / 0 | 0.3 ms |
| zgc-8, `still` with every track on | 692 / 383 / 692 ms | 62.9 (62.9) ms | 6.0 ms | 5.0 ms | 0 / 0 | 0.3 ms |

The last is `examples/still.live.kts`, which reads its recordings from the disk, over 20 recompiles.

The studio's window was measured apart, by a harness that is not in the build: the same heavy script
in the studio itself, under ZGC with eight blocks, evaluated 30 times by its button with a pad's
fader in the hand every other time. It played on the film's silent output, which takes sound at the
pace of a device and is not one.

| Page | Lowest queue | Longest block | Lag | Frames, median / p95 / longest |
|---|---|---|---|---|
| Score | 62.2 (78.3) ms | 26.2 ms | 0 ms | 6.9 / 14.5 / 67 ms |
| Spectrum | 52.6 (75.2) ms | 26.2 ms | 0 ms | 7.3 / 15.4 / 56 ms |

- The compiler and the engine leave the queue where it was with nothing compiling.
- The window costs up to 23 ms of the queue, which leaves more than half of the 93 ms. A block took
  up to 26 ms beside it, which is longer than two blocks last: two blocks hold for the engine alone
  and are not to be offered in the studio.
- A frame is late now and then as a script comes in, and the sound is not.

### 2026-12-24, with completion beside it

`zgc-8`, the studio's own host and engine on `live.live.kts`, thirty evaluations a second apart, and
the host asked what follows a dot every 300 ms all the while: 95 questions, no failure. The queue was 62.9 ms at
its lowest, the longest block 8.4 ms, and there was no dropout. The host for it was a throwaway.

In the first seconds, while the completion warms up, the queue went down to 26.4 ms, with no dropout either.

### 2026-12-25, the audio thread's priority

On Windows 11 with IntelliJ's JBR, ZGC and eight blocks, a block now and then took 25–48 ms with the
audio thread on a CPU for none of it: at the usual priority it waits for a core behind the JIT's
threads, the collector's and the compiler. No pause of the JVM was longer than 3 ms. It renders at
the top priority since.

| Script | Priority | Recompiles | Lowest queue | Longest block |
|---|---|---|---|---|
| `live.live.kts` | usual | 20 | 38.9 (55.9) ms | 47.7 ms |
| `live.live.kts` | top | 20 | 53.5 (53.7) ms | 11.3 ms |
| a heavier one, not kept | usual | 30, not prewarmed | **0.0** ms, three times | 99.6 ms |
| the same | top | 30 | 50.0 (53.6) ms | 21.2 ms |

Of five more runs of the heavier one at the top priority, 25 recompiles each, four kept 37 ms or more
queued. In the fifth the device reported an empty queue for some milliseconds as its clock leapt,
with no long block. That was before the bench could tell such a report from a dropout, so it is
not settled.

To read a bad run: a `spike` is a block longer than two blocks last, with how much of that the
audio thread was on a CPU. Near none, it was kept waiting; near all, the work was slow. A `low
queue` with a short gap between blocks is the device misreporting, as a queue of several blocks
cannot run dry while blocks keep coming. Those just after Play are the queue filling.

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
