# Kotlin live coding on the groovebox engine

A plan for a live-coding studio: Kotlin code in an editor of its own, played by the groovebox
engine in the same JVM, with the engine diagram and the scope of the box beside the code. It is
punkt's idea (patterns as Kotlin data, reloaded while they play) without SuperCollider.

The plan is written so that several agents can work on it at once, each on its own branch and
its own files. Phase 0 comes first and is one agent's; after it the workstreams of phase 1 run
in parallel, and phase 2 puts them together.

## What is already known

Measured on 2026-12-21 (Windows 11, JDK 25 from IntelliJ's JBR) with the harness in
[`bench/`](../../bench/): DemoJam playing on the engine, silent but fully
rendered, while punkt's own `executeScript` recompiled a `live.kts` written in punkt's DSL thirty
times, every two seconds, in the same JVM.

- **Compiling in the same process is fine.** With the default 93 ms output buffer, thirty
  recompiles left the device queue at 52–55 ms at its lowest, exactly as low as with no
  compiles at all, under both G1 and ZGC. No dropout.
- **A small buffer needs ZGC.** At 23 ms, G1's pauses (up to 28 ms) are longer than the
  buffer and it drops out even with nothing compiling. ZGC's pauses stay under 2 ms (under 5 ms
  with a 512 MB heap). Launch the studio with `-XX:+UseZGC`.
- **Compile times.** The first compile is 2.5–2.9 s, cold; after that 150–500 ms, about 200 ms
  in the middle. The JVM with the Kotlin compiler in it held about 2.1 GB.
- **Synths must be the live ones.** A synth taken straight from `Sounds.resolveSynth` renders
  each note whole; the engine used to do that in the audio thread, in the block that starts the
  loop, which took 115–140 ms for a new track (fixed in eb6b8a0: those notes are now rendered
  ahead on a thread of their own). `Instrument.of(name).synth()` gives the `LiveNovasawSynth`
  that renders voices as they play, never showed a spike, and has knobs and effects besides.
  The bridge uses it.
- **What is left in the engine.** A jam that arrives within a few hundred ms of a loop
  boundary can still have notes rendered in the audio thread (26 ms for a block in the harness).
  Only raw, non-live synths do that; workstream F takes it on.

punkt's protocol to SuperCollider (`/s_new` per note, timetagged bundles, ~30 SynthDefs, buses
and groups) is not reimplemented. The engine already reads a whole `Jam` every block and
compiles the next loop at its boundary, which is what punkt's reload-per-bar does anyway.

## Decisions

Taken, unless the owner says otherwise before phase 0 starts:

1. **One repository.** groovebox-java becomes a multi-module Gradle build, and the studio is
   new modules in it. The studio reuses the box's JavaFX views and controls, and one checkout
   lets agents work in worktrees of the same repository. punkt stays as it is, on
   SuperCollider; its DSL is copied in (it is the owner's own code, Apache 2.0).
2. **In-process.** The script host, the engine and the UI share one JVM, launched with ZGC.
   No OSC. A remote protocol can come later on top of the same bridge.
3. **JavaFX for the studio**, with [RichTextFX](https://github.com/FXMisc/RichTextFX)'s
   `CodeArea` as the editor, because the scope and the engine diagram are JavaFX already.
4. **Scripts are Kotlin scripts** with a script definition of their own (`*.live.kts`): default
   imports for the whole DSL, so a script needs no imports, and the receiver is the jam.
5. **A change is heard at the next loop boundary**, as in the box and in punkt; Ctrl+Enter
   evaluates, and Ctrl+Shift+Enter evaluates and takes it now (`LiveSession.takeNow`).
6. **Code completion comes after the first working studio** (phase 3), from a spike between
   `kotlin-scripting-ide-services` (the REPL completion the Kotlin Jupyter kernel uses) and
   JetBrains' Kotlin LSP. Errors with their positions come in phase 1, from the compiler.

Open, for the owner: the studio's name (`studio` below), and whether punkt should later move onto
the new DSL module.

## Modules after phase 0

| Module | Language | What | From |
|---|---|---|---|
| `core` | Java | `model`, `audio`, `synth`, `livecode`, `midi`, `session` | today's `src/main`, no JavaFX |
| `ui` | Java | `controls`, `ScopeView`, `EngineView` and their canvas, `Look` | moved out of `app`, made public |
| `box` | Java | the groovebox app, packaging, film, shots, reel | the rest of today's build |
| `live-dsl` | Kotlin | patterns, melody, scales, chords, params, LFOs | ported from punkt |
| `live-engine` | Kotlin | DSL notes and params to `Song`/`Jam`, transport | new |
| `live-host` | Kotlin | compiling and evaluating `*.live.kts` | new, from punkt's `live` |
| `studio` | Kotlin | the editor app | new |
| `bench` | Kotlin | the measurement harness, not in `test` | `docs/plans/kotlin-live-bench/`, done |

Dependencies run one way: `studio` → `live-host`, `live-engine`, `ui`; `live-host` → `live-dsl`;
`live-engine` → `live-dsl`, `core`; `live-dsl` → `core`, for its mini-notation parser only; `box` →
`ui` → `core`.

## Phase 0: the split and the contracts (one agent, first)

Everything else builds on this, and it touches every file of the build, so nothing runs
alongside it.

1. Split the build into `core`, `ui` and `box` as above. Everything from `session` down goes to
   `core`, as AGENTS.md already promises it is plain Java. `EngineDiagram` and `EngineView` read
   `Session` for track names, mutes and the master mute: put those behind a small interface in
   `ui` (`EngineSource`: lane names, heard, master muted, mute) that `Session` implements.
2. Keep every Gradle task working: `test`, `run`, `installDist`, `packageApp` (the jpackage
   module list), `filmTake`, `filmCut`, `filmShort`, `readmeShots`, `demoReel`, and the
   workflow in `.github/workflows/package.yml`. Update AGENTS.md and the README's build lines.
3. Add the Kotlin modules empty, with the contracts that let phase 1 run in parallel:
   - `live-dsl`: punkt's data classes as they are (`Note`, `Synth`, `Sample`, `Loop`,
     `ParamMap`, `Value`, `Computable`, `FX`), copied from `punkt/src/main/kotlin/.../pattern`,
     `param` and `fx`, without the builders.
   - `live-engine`: the interface `LiveEngine` (`play`, `stop`, `publish(LiveJam)`, `takeNow`,
     `position`, `scope(): AudioScope`, `monitor(): EngineMonitor`, `engineSource`) and
     `LiveJam` (bpm, beats per bar, tracks of DSL notes, track settings), with a fake that
     plays nothing.
   - `live-host`: the interface `ScriptHost` (`evaluate(source): Evaluation`, where
     `Evaluation` is either a `LiveJam` with timings or diagnostics with line, column and
     message), with a fake.
4. Done when the box builds, runs and packages exactly as before, all tests pass (442 at the
   time of writing), and the empty modules compile.

## Phase 0 as built

Where the contracts came out differently from the sketch above, the code is what counts:

- `EngineSource` is in `core` (`io.groovebox.session`), not `ui`: `Session` implements it and
  `live-engine` hands one out, and neither may depend on `ui`. Lanes are read by index
  (`lanes`, `laneName`, `laneChannels`, `muted`, `heard`, `setMuted`, `masterMuted`), and
  `revision()` changes whenever they may have, so the page reads them again only then.
- `ui` has `EngineView` as well as the diagram, so the studio gets the whole engine page with
  its mute buttons. Its master filter switch is the interface `MasterFilter`; the box's XY pad
  gives one with `masterFilter()`. `Playhead` is the bar and sixteenth clock the views share.
- `LiveJam` and `LiveTrack` are in `live-dsl` (package `io.groovebox.live`): a script makes one,
  so the host needs the DSL and not the engine. A jam is a loop of `lengthBeats` at `bpm`, its
  tracks known by name from one jam to the next.
- `LiveEngine` gives `live(): AudioEngine.LiveSession?` in place of `scope()` and `monitor()`,
  since `ScopeView` and `EngineView` observe a session; also `playing` and `close()`.
- `ScriptHost.evaluate` returns a `CompletableFuture<Evaluation>`, which never fails.
  `Evaluation` is `Success` (jam, timings, warnings), `Failure` (diagnostics, timings) or
  `Superseded`. A `Diagnostic` has a severity, a message and a 1-based range.
- `Computable.compute(beat)` takes only the beat: punkt's `State` was SuperCollider's.
  `MidiOut` is not copied; `LFO` and the builders are A's.
- Packages: `io.groovebox.live.pattern`, `.param`, `.fx` (A adds `.melody`),
  `io.groovebox.live.engine`, `io.groovebox.live.host`, and `io.groovebox.studio`.
- The fakes: `FakeLiveEngine` keeps what is published and moves its playhead on `advance`;
  `FakeScriptHost` reports an error wherever the word `error` is, and otherwise makes a silent
  track for each line starting `track`.
- `studio` has a build file and no code; D adds the application plugin and RichTextFX. `bench`
  is not a module yet; E makes it.
- The box's jars are `groovebox-core`, `groovebox-ui` and `groovebox-java`; its install folder is
  `box/build/install/groovebox-java`. The package, the takes, the shots and the reel stay in the
  root's `build`.

## Phase 1: five workstreams in parallel

Each workstream is one agent on its own branch (`live/<letter>-<name>`), in a worktree. It
touches only the files listed, codes against the phase 0 contracts and their fakes, and keeps
the repository's conventions: a fix with a test seen red, Javadoc (KDoc) on every public type,
comments that say why.

### A. DSL (`live-dsl/**`)

Port punkt's builders and helpers on top of the data classes: `patterns`, `repeat`, `cycle`,
`phrase`, `Scale`, `Chord`, `Intervals`, `degrees`, `arp`, `every`, `LFO`, `amp`, `track`,
`params`, `fx`, `mute`, and their tests from `punkt/src/test`. Drop what only SuperCollider
means (`MidiOut` goes too, until phase 3). Add what the engine has and punkt had not: the
drum voices by name (`kick`, `snare`, `closedHat`, `openHat`, `clap`, `fatKick`) next to sample
names. Done when punkt's README examples compile and their tests pass.

### B. Engine bridge (`live-engine/**`)

Implement `LiveEngine` on `AudioEngine.playLive` and `Playback`:

- a `LiveJam` becomes a `Jam`: samples on drum voices (by drum name, or punkt's sample names
  mapped: `bd_*` to kick and so on), each synth track on an `Instrument.of(name).synth()` kept
  from jam to jam so its voices, channel and effect tails carry on;
- synth params map onto `SynthParams` through its `with…` methods, track effects onto
  `EffectParams`; a computed param (an LFO) is set every beat from a scheduler, since the audio
  thread reads params through a volatile record the moment they change;
- punkt's synth names map onto the box's (`tb303` to `acid`, `lead` to `anthem`, `tr808` to
  `sub`, …), unknown names fail with the list of known ones;
- position and the live session are passed through; the scope and the engine page attach
  their own taps to the session, as in the box.

Done when a test renders a jam offline (as `AudioEngineLiveTest` does, no device) and hears the
notes, the synth and a changed param.

### C. Script host (`live-host/**`)

Implement `ScriptHost` with Kotlin scripting:

- a script definition for `*.live.kts`: default imports of `live-dsl`, a receiver to declare
  tracks on, and the classpath of the studio;
- one host and one compilation configuration for the session, as punkt's
  `LiveReloadingStateProvider` does, and a warm-up compile at start so the first real one is not
  the 2.5 s cold one;
- compiling on a thread of its own; a newer request cancels or supersedes an older one;
- diagnostics with line and column; a script that throws keeps the old jam playing;
- timings in the result, for the studio's status line.

Done when tests compile good and broken scripts and check the jam and the diagnostics.

### D. Studio shell (`studio/**`)

The JavaFX app against the fakes:

- a `CodeArea` with Kotlin highlighting (keywords, strings, numbers, comments, the DSL's names),
  line numbers, error underlines and a gutter mark from `Evaluation` diagnostics;
- open and save a file, Ctrl+Enter and Ctrl+Shift+Enter, a transport bar (play, stop, bpm,
  bar and beat), a status line (compile time, errors);
- the box's `ScopeView` and `EngineDiagram` from `ui` beside the code, fed by the engine's
  `AudioScope` and `EngineMonitor`;
- the launcher sets `-XX:+UseZGC` and `--enable-native-access=ALL-UNNAMED`.

Done when the app opens on a sample script, highlights it, shows fake errors where they belong,
and draws the scope and diagram from a fake engine.

### E. Bench (`bench/**`)

Move the harness that was in `docs/plans/kotlin-live-bench/` (now [`bench/`](../../bench/)) into the build as the `bench` module (its own
task, never part of `test`), playing through `live-engine` and `live-host` once they exist and
through punkt's `executeScript` until then. Keep the report: compile times, the lowest device
queue, the longest block, and the pauses from `-Xlog:safepoint`. It is how phase 2 shows it did
not bring dropouts back.

### F. Loop lookahead (`core/.../audio/AudioEngine.java` and its tests)

The rest of the dropout eb6b8a0 fixed: queue the next loop a little before its boundary rather
than in the block that starts it, so a jam published late still has its notes rendered off the
audio thread. Mind `takeNow`, `waiting` and the tempo map, which all assume the loop is compiled
at its boundary. A test that publishes a jam a block before the boundary and sees no rendering
in the audio thread, seen red first.

### Who owns which files

| Workstream | Files | Depends on |
|---|---|---|
| 0 | the whole build | – |
| A | `live-dsl/**` | 0 |
| B | `live-engine/**` | 0 (contracts), A only for real notes in tests |
| C | `live-host/**` | 0 (contracts), A for the default imports |
| D | `studio/**` | 0 (contracts and `ui`) |
| E | `bench/**` | 0; B and C to measure the real thing |
| F | `core/src/**/audio/AudioEngine*.java` | 0 |

B and C can start on the data classes from phase 0 and pick up A's builders when A merges. A
change one workstream needs in another's files goes to its owner, not into its branch.

## Phase 2: putting it together (one agent)

Left for phase 2 by the workstreams:

- C and A each made a receiver: C's `JamScope` (the script's) and A's `jam { }` builder
  (`JamBuilder`, which groups untracked notes by synth, `drums` or loop). Keep one: move
  `JamScope` to `live-dsl` or make `JamBuilder` the script's receiver. The packaged runtime needs the modules the embedded compiler reads
  through `jrt:/` (at least `java.xml`, `java.management`, `jdk.zipfs` beside the box's).
- D: the studio holds `FakeLiveEngine` and `FakeScriptHost` in `Studio`; swap them there.
  Check the sample script and `KotlinHighlighter.dslNames` against A's DSL. The root
  `./gradlew run` skips `:studio:run` unless it is named by path.
- B: A's DSL makes effects the bridge refuses: `hpf`, `djf`, `squiz`, `waveDist`, `chop` on a
  note, `comp`, `chorus` on a track (the box's channel filter only cuts the top). Map them, drop
  them from the DSL, or fail them with a clear message, and test a script from A's README
  through B. Per-note params are per synth per track (first note wins). A pitch that changes
  per bar lengthens the engine's loop, so an edit lands only at its end. Wanted in `core`: a
  public offline renderer (B's tests and E's bench put one in `io.groovebox.audio`), and
  possibly an absolute beat in `Position`.
- F: a late jam that needs whole-rendered notes (a non-live synth) waits one loop, with its
  tempo, gains and length; a late `takeNow` still renders in the audio thread, on purpose.
  "`waiting`" in F's brief is `Session.waiting(Song)`: it still holds, since a jam deferred
  that way differs in its notes.
- E: the bench measures through the `ScriptHost` and `LiveEngine` contracts (`--host`,
  `--engine` take a class name); add a `live` preset for `KotlinScriptHost` and
  `GrooveboxLiveEngine` and a `.live.kts` that carries a whole jam's load, since the real engine
  plays the script alone, not DemoJam under it.
- A: `chop` carries only `"chop" to n`; the engine works out the beat length. `.track(n)` can
  put several synths on one track, so B needs a rule for that. Effect names to map: `reverb`,
  `delay`, `djf`, `comp`, `chorus` on a track; `lpf`, `hpf`, `djf`, `squiz`, `waveDist`, `dist`,
  `krush`, `chop` on a note. A drum's engine voice is `Drum.valueOf(sample.drum!!.name)`.

Done in phase 2 so far (the studio plays scripts):

- One receiver: a script is the body of a `jam { }`, run on A's `JamBuilder`; C's `JamScope`
  is gone. `bpm` and `beats` take any number and may be set anywhere in the script, since
  patterns are cut to the length only when the jam is built. `PatternBuilder` is a
  `@DslMarker` scope, so a `track { }` block cannot declare a track, and `+` takes a note or a
  list of notes as well as a pattern.
- Effects: `reverb` takes punkt's `level` and `drywet` (one mix, their product), `krush` its
  `bits` and rate `crush` (the box's one crush amount, the worse of the two), `djf` its 0–1
  position (the low half a low-pass from 20 Hz to 10 kHz, the high half a high-pass over the
  same range), `waveDist` its `shape` (the FOLD saturation), `delay` its `echo` (beats between
  repeats) and `echotime` (beats until they are gone). `squiz`, `comp` and `chorus` fail
  with a message that names them punkt's and lists what plays.
- The studio runs on `KotlinScriptHost` and `GrooveboxLiveEngine`; `--fake` gives the fakes,
  which `studioShot` uses. A jam the engine refuses is an error in the status line and the old
  jam plays on. `:studio:run` starts in the root, where `samples/` is. The sample script is a
  jam body, tested through the real compiler and bridge; the highlighter knows the new names.
- `KotlinScriptHost.close()` no longer interrupts its thread: an interrupt that landed while the
  compiler read a jar closed a channel shared across the JVM, after which no host found the
  standard library. It was a flaky host test (one run in four or six).

- The editor has a light theme beside the dark screen (View, Light paper, kept between starts),
  Ctrl+/ comments out the caret's line or the selected lines and back, and an Examples menu
  opens `disco.live.kts`, the box's disco demo as a script, tested note for note against
  `DemoJam`.
- Under the code, the box's screen shows a track of the jam at a time, picked by its pad: a
  drum track as rows of steps, a melody as a piano roll, a bar at a time after the playhead
  (now the bands of the score, below). `--silent` runs the real compiler on the fake
  engine, and `studioShot -Pcompile -Ptrack=<name>` takes its picture.
- The DSL reads chords by name: `progression("Am9 Fmaj9 Dm9 E7b9")`, `chord("C#m7")`. A line is
  written in the notes of its bar's chord (`chord.tone(n)`, `chord.root()`), and `.voiced()`
  plays a progression as a pad, its voices moving as little as they can round the loop. The
  disco example uses them and has no MIDI numbers left; its pad is voiced by the DSL, the rest
  still note for note the demo's.
- The DSL reads the box's mini-notation, by the box's own parser: `s("bd ~ sd ~")` for drums and
  `line("0 ~ 3 1").over(chords)` for a melody in notes of its bar's chord, or of a scale, with
  `.amp("0.9 0.5")`, `.length(…)`, `.swing(…)` and `.bars(1..7)`. The rows of a multi-line string
  are bars, and so is what `|` parts. `disco-kotlin.live.kts` is the
  demo without it, which the studio opens on, in `chords.phrase(cycle(0, 3), cycle(3.of(1.5, 2.5).then(4)))`, to compare. `0@6 3@10` gives steps their lengths and `[~ 0]!3` writes one
  three times, so a sparse line needs no grid of rests; the box's code reads both too.
  The disco example is written in it, but for its kick, a `repeat(1)`: an even beat reads best as
  Kotlin and a phrase as a pattern, and a track mixes both.
- A note knows where in the script it is written (`Note.written`, package `live.source`), and the
  editor lights those words as they sound: bright when hit, dimmer while held. A pattern reads
  its place from the line of the script that calls it, so a string put together as the script
  runs has none; its notes, like those of plain Kotlin, light the line that plays them. The
  numbers given to `repeat`, `cycle` and `degrees` have places too: the `1` of `repeat(1)` is
  lit on every beat. The lit
  jam is the one heard (`LiveEngine.heard()`), not the newest, and its places follow the text as
  it is edited (`TextTrail`, `Glows`).
- The moment a script sent with Ctrl+Enter begins to be heard, at the loop boundary and not when
  it is compiled, its new lines flash in the pads' amber and fade in under a second (`CodeFlash`). They
  are new against the script heard before it (`SentScripts`, `NewLines`); where lines were only taken
  out, their neighbours flash, and in a folded track its band does. The whole script flashes, more
  softly if it is long, when it is the first, when most of it is new, or when nothing is. A knob does not flash, as it was
  heard when turned, and neither does a script with an error.

- The studio is laid out as the box: the script on its screen, and a row with Play, the clock and
  a pad for each track. A pad is bright as its notes are hit, a click on its name goes to its
  track in the code, and its M mutes the track in the engine, by name, until it is pressed again.
  Under the code, one at a time, are Scope and Engine; Score is the code alone. Only the page
  shown listens to the engine, which has one tap for each. The window goes down to 960 × 600.
- The pads are the mixer (`TrackPads`, `PadFader`). Along the bottom of each are its level and the
  handle of its gain, on one scale in decibels from −48 to +6 (`LevelScale`), and the last cell is
  the master's level. The levels are the engine's own (`LiveSession.levels()`), after the gain and
  before the effects, and need no tap, so they move whatever page is open. The handle turns
  `gain = …` in the script as a knob beside the code does; a track with none is given a line for
  it when its handle is first moved, and a gain that is worked out has a mark and no handle.
- Scope shows the sound in one of two ways (`ScopePage`): Waves, the box's oscilloscope of the
  master, or Spectrum (`SpectrumView`), the tracks over one another by pitch with the mix as a line
  over them, to see where two of them meet. The tracks come through `TrackScope` as they are
  heard, after their gain and effects and before the limiter, and only while they are shown.
  `Spectrum` measures them on the window's thread: a sixth of an octave to each side of a pitch,
  over the last 186 ms.
- The script is a score (`Score`): a ruler of the loop's bars and chords, and over the code of
  each `track("name")` a band with the notes of its whole loop, the playhead and what sounds. An
  arrow folds the code away under the band, and View folds or unfolds all; an error or an edit in
  folded code unfolds it. The notes of a band are hidden by the button beside its name, or all of them
  with View, Piano rolls (Ctrl+Shift+P), which is kept for the next start; the band is then a strip
  with the name, and still folds (`Rolls`). It is still one text in one editor: the room for the bands is made with
  paragraph styles (`ScriptEditor.arrange`), which no undo sees. A track the script does not make
  by name has its band under the ruler.
- Beside the code of a track are knobs to its numbers, six at most (`ScriptKnobs`): those written
  out in `params(…)`, `fx("…", …)`, `delay(…)`, `reverb(…)` and `gain = …`. One that is worked
  out, an LFO or a `val`, has none. A turn changes the number in the script and, in the same
  frame, the param in the engine (`LiveEngine.turn`, `KnobTurn`), in the middle of a loop and with
  nothing compiled. When the knob is let go the script is compiled, only to see that it makes the
  jam that plays; with other changes in it that waits for Ctrl+Enter. The knobs stand by the lines
  their numbers are on, in as many groups as that takes (`KnobPlan`). Where the lines are long they
  stand in two columns, by the top of the track, or under the code.
- Ctrl+. plays and stops, and so does Space when the script is not what is typed into. There is no
  pause: the engine starts a jam from its first beat.
- `studioShot` takes `-Ppage`, `-Pmute`, `-Psize`, `-Pfold=<track>`, `-Punroll=<track>`, `-Pturn=<track>/<knob>` (or `-Pturn=<name>` for a `knob`) and
  `-Pshot=<file name>` too.

- A script plays its own recordings: `sounds("../punkt-work")` names a folder laid out as punkt's,
  one-shots in `samples` and loops in `loops` as `<bpm>_<beats>_<name>.wav`, found from the root.
  A file there comes before a drum of its name. A loop is stretched to the jam's beats as a tape
  is, pitch and all, and may be longer than the jam. The files are read by `Recordings` and played
  by `RecordingSynth`, a synth whose notes are pieces of them, so `core` knows nothing new and
  they are rendered ahead as other whole notes are. A one-shot whose name is a kick's, as
  `bd_haus` is, strikes the sidechain as the kit's kick does.
- `chop` gates a note: a recording for real, a synth by striking it again each time the gate
  opens; a drum of the kit cannot be chopped. The engine has a channel high-pass and a pan now
  (`ChannelFilter.HIGH_PASS`, `EffectParams.pan`), so `hpf`, `pan` and the upper half of `djf` play.
- Every sample, loop or kit drum with effects of its own is heard through a channel of its own, so a
  track can hold the whole kit and its loops with the drive on one loop only; the sounds without
  any share the track's channel. The track's effects are on all of them.
- `synth("piano")` is a real piano, `PianoSynth` in `core`: stiff strings in threes, a felt hammer
  and dampers, all in code. It has no params but `pan`; its tone is its track's `lpf` or `hpf`.
- `examples/still.live.kts` is "Still D.R.E." as the author's post remade it in punkt, on their own
  recordings, which are not here; the tracks of another punkt script called `still` wait in it
  muted. Its levels were set offline, not by ear.

- The bench measures the studio's own compiler and engine (`--host live`, the default) on a script
  heavier than the examples, `bench/scripts/live.live.kts`. Thirty evaluations under ZGC with the
  default buffer left 63 of its 93 ms queued at the lowest, as with nothing compiling, and with the
  studio's window open 53 ms. No dropout; the numbers are in `bench/README.md`.

- A script that never ends is stopped after two seconds, or once it has made 256 MB of values,
  since a list without end fills the memory sooner and takes the audio thread down with it. It
  fails on its line, the old jam plays on and the next script is compiled as usual. Java cannot
  stop a thread, so the host puts a check into the script's compiled code where its loops turn
  back and its functions begin, and the DSL's endless patterns check as they go. A loop of a
  library's own, with nothing of the script in it, can only be let go of: it runs on below
  everything else until the studio closes. A pattern of steps with no length, `repeat(0)`, fails
  at once.

- The effects over the whole mix are the box's performance pads, in a `master { }` of the script:
  `djf`, `dub`, `crush`, `dirty`, `talkbox` and `scatter`, each a number from 0 to 1 or an `LFO`, and
  `stutter(times, at, length)` and `beatRepeat(times, at, length)`, which come round with the loop
  and are its last beat unless told where. The block has a band and knobs as a track has, and its
  numbers are heard at once when turned.
- The two repeats start and end on their beats in the engine itself (`Fill`), as a studio that told
  it when would be late by the audio buffer. The first slice plays, and is what repeats.
- The filter has a pad of its own beside the master's, which turns the number of `djf`, and writes a
  `master { }` at the end of a script that has none. The engine page's switch turns the same one.
  A filter that an `LFO` moves is only shown there.
- There is one stutter and one beat repeat to a script.
- `Studio` is the window and nothing else: `ScriptSession` evaluates the script, publishes its jam and
  turns its knobs, seeing the editor as an `OpenScript` and the window as a `SessionView`, and
  `ScriptDocument` knows the script's file and whether it is saved. The rest of `io.groovebox.studio`
  is in packages that depend one way, listed in `AGENTS.md`.

`packageApp` packages the studio beside the box, as GrooveboxLive, and a release carries both. Its
runtime needs `jdk.management` too, for what a script allocates. The packaged studio's `--check` runs
the examples on that runtime, so a module left out is found before a release.

Merge A, B, C, D (in that order), then wire them: the studio evaluates through `live-host`,
publishes through `live-engine`, and draws the real scope and engine. Done when, end to end:

- a script plays, an edit and Ctrl+Enter is heard at the next bar, a broken edit shows its
  error inline and the old jam plays on;
- the bench (E) shows no dropout across thirty evaluations with the default buffer, under ZGC;
- `packageApp` builds the studio too, with every module its runtime needs (the Kotlin compiler
  and scripting host need modules the box does not; a missing one fails at run time, not in the
  build).

## Phase 3: in parallel again

- **Completion**: done, with `kotlin-scripting-ide-services`. In the spike it knew the scripts'
  receiver, imports and types as it is, read past errors, and answered in 0.1 to 0.5 s in this JVM,
  beside a compile and with no more memory after sixty questions; it needs a new compiler object for each
  question, as one asked twice fails. JetBrains' LSP was not tried after that: it is a process of its
  own that would have to be taught the script definition. The library stands on Kotlin's old front
  end (K1), so a later Kotlin may drop it.
  - `ScriptHost.complete` asks it on a thread of its own (`Completer`), so an evaluation never waits.
    The editor sends the script without the word and without the other tracks, which halves the time,
    and narrows the answer itself as the word is typed (`CompletionPopup`, `Suggestions`).
  - The list opens after a dot and with Ctrl+Space, the DSL's names and the script's own first. In a
    string that names a synth, a sample, a loop, an effect or a param it lists the engine's names and
    the recordings in the script's folders (`KnownNames`), which the compiler knows nothing of.
  - Between the brackets of a call the editor tells what it takes, by name and type, with the parameter
    being written the brightest (`ParameterPopup`, `CallAt`). It comes as the call is typed and with
    Ctrl+P, and Escape puts it away. The compiler names the parameters only inside the brackets and tells
    the overloads apart only before them, so `ScriptHost.ways` asks it twice and `Way` puts the two together.
  - In the bench thirty evaluations with a question every third of a second beside them left the same 63 of
    93 ms queued as with nothing compiling.
- **Knobs from code**: done. `val bright = knob("bright", 800, 200..4000)` in a script is a number with a
  knob in the studio, of a range of its own, to be used in as many places as one likes. The value is
  in the call because the script is what holds the sound: a turn writes it there, as with any knob.
  - What it gives is a `KnobNumber`, a `Number` that remembers its knob and what was reckoned with it, so
    `bright * 2` turns too. A turn (`Knob.Named`) finds it in every param, gain and effect of the jam and is
    heard at once. Where a number is no longer one by the time there is a jam (a note's length or `amp`, the
    pieces of `chop`) it is heard from the next loop, when the script settles.
  - The knobs made outside the tracks stand by their lines (`ScriptKnobs.loose`), and those in a track with
    its own, over the six. The knob is found in the text, so its three numbers have to be written out.
  - Two knobs of one name are an error. MIDI in has these names to drive.
- **Pattern view**: the notes of the jam on a timeline under the code, with the playhead (punkt
  had this over a websocket). The bands over the code show
  this already; an editor of the notes themselves is what is left.
- **MIDI**: external MIDI out through `ExternalMidiOutput`, MIDI in to audition and to drive
  `knob`s.
- **Docs**: done. The studio's guide is a page of the site, `docs/studio.html`, and only there, so nothing is said
  twice. Its scripts are compiled by `StudioGuideTest`, and the jam it builds is an example in the studio.

## Working on another computer

- Push `main` first: eb6b8a0 (the engine fix) and this plan are only on the computer they were
  made on until then.
- Clone groovebox-java and punkt side by side (`Sandbox/groovebox-java`, `Sandbox/punkt`): A
  ports from punkt's sources, and the bench reaches punkt through `includeBuild("../punkt")`.
- JDK 25: Gradle's toolchain finds or downloads it. On the first computer the JBR bundled with
  IntelliJ (`C:\Program Files\JetBrains\IntelliJ IDEA 2026.3.2\jbr`) served as `JAVA_HOME`.
- One worktree per workstream, one agent per worktree. Hand an agent its workstream's section
  of this file as the brief, with the decisions and the ownership table.
- Keep the status here up to date when a workstream merges, and nowhere else, so two branches
  never edit it at once.

## Status

| Step | State |
|---|---|
| Measurement in one JVM | done, results above |
| Engine renders a new synth's notes ahead | done, eb6b8a0 |
| Phase 0 | done on `live/0-split`, see "Phase 0 as built" |
| C. Script host | merged (03135ba): `KotlinScriptHost`, receiver `JamScope` (now `JamBuilder`); cold compile 2.7 s, warm 250 ms |
| A. DSL | merged (19e6e5c): punkt's builders, `melody`, `DrumVoice`, `jam { }`; scripts import `melody` |
| D. Studio shell | merged (14acba3): RichTextFX editor, transport, status, scope and engine page on the fakes; `:studio:run`, `:studio:studioShot` |
| B. Engine bridge | merged (cf17656): `GrooveboxLiveEngine`, `JamBridge`, `JamFollower`; knobs switch at the loop boundary with the notes, LFOs every sixteenth |
| F. Loop lookahead | merged (50649e1): the next loop's jam is settled 300 ms before its boundary; a late jam with notes to render plays a loop later, one without plays on time |
| E. Bench | merged (48db271): `:bench:bench`, `:bench:benchAll`, `-Ppunkt`; 93 ms buffer with ZGC, no heap cap |
| Phase 1 | done; all six merged into `kotlin-live` |
| Phase 2 | done: the studio plays scripts on the real host and engine; the bench shows no dropout; a script that never ends is stopped; the effects over the mix are in the script; the studio is packaged with the box |
| Phase 3 | started: completion is in the editor, knobs from code, and the guide |
