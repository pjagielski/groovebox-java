# groovebox-java

A groovebox in plain Java 25: JavaFX for the box, Java Sound for the output, every sound
synthesized in code. No samples and no MIDI files are shipped. A live-coding studio in Kotlin on
the same engine is being built beside it, by [the plan](docs/plans/kotlin-live.md).

## Build, test, look

- `./gradlew test` runs everything, in every module. The tests render audio offline and open
  no audio device.
- To count results, read the XML in each module's `build/test-results/test/` (`core/build/…`,
  `ui/build/…` and so on). Delete those directories before the run, because an up-to-date task
  leaves the old files there.
- `./gradlew run` opens the box on `DemoJam`. With `--args="--config <jam.properties>"` it opens
  a jam whose melody comes from a MIDI file instead.
- To see the box start without sound, run `./gradlew installDist`, then start
  `box/build/install/groovebox-java/bin/groovebox-java` under a timeout. It stays silent until Play
  or Space is pressed. A click on the screen or on a pad auditions a sound.
- `./gradlew packageApp` puts the box into `build/package/Groovebox` and the studio into
  `build/package/GrooveboxLive`, each with a trimmed Java runtime, with jpackage, for the system it
  runs on; `:box:packageApp` or `:studio:packageApp` makes one, and `-PpackageType=dmg` or `deb` an
  installer. It wants a full JDK 25: the runtime of an IDE has no jpackage. The task is in
  `gradle/package.gradle.kts`, and each module says what goes in. The runtime holds only the modules in
  `packageModules`: a class from another module fails at run time, not in the build. So start the
  packaged studio with `--check`, which runs its examples with no window and no sound, and ends with 1
  if one fails. The packages workflow does that on every system. The package lands in the root's `build`, as the box's other
  outputs do: the takes, the shots and the reel. `.github/workflows/package.yml` packages for Windows, macOS and
  Linux, and a tag `v*` drafts a release with the packages.

- For the README film, start with [the production guide](docs/film.md). Preserve the source
  takes before running `clean`. Use a separate `-Ptakes` folder for a new edit.
- The film in the README, `docs/demo.mp4` and `docs/demo.gif`, is made in two steps, and neither
  makes a sound. `./gradlew filmTake -Ptake=LeadJam` (or `Return`) records a take in an invisible
  window through a silent audio line into `build/takes`: `LeadJam.mkv` and `LeadJam.wav`.
  `./gradlew filmCut` then cuts and captions the takes by `box/src/film/cut/demo.ffscript` into
  `build/takes/demo.mp4` and `demo.gif`, which are copied to `docs` by hand. Captions use the
  final film clock and Windows fonts. The first ten seconds come from `engine.mkv` and
  `live.mkv` and their WAV files, whose code was not kept: they must already be in the folder,
  and `-Ptakes=<folder>` points both tasks elsewhere. `./gradlew filmShort` cuts thirty seconds
  from the drop out of `demo.mp4`. The code is in `box/src/film`.
- `./gradlew readmeShots` takes `drums.png`, `melody.png` and `loop.png` for the README and the
  user guide into `build/shots`, silently, from `box/src/film`; they are copied to `docs` by hand.
- The Pages site is `docs`: `index.html` leads to the audio guide and to the studio's guide, `studio.html`.
  `StudioGuideTest` compiles every script in the studio's guide and looks for every synth, param and effect
  in it, so what the DSL gains or loses goes into the guide too. Its finished jam is the example
  `first-jam.live.kts`, and is changed in both. Its pictures are taken silently by
  `./gradlew :studio:studioShot -Pcompile -Pshot=<name>` into `build/shots` and copied to `docs` by hand:
  `studio` as it opens, `studio-knobs` with `-Pscript=<first-jam> -Pturn=bright`, `studio-engine` with
  `-Pscript=<first-jam> -Ppage=Engine -Ptrack=bass`, and `studio-hint` with a short script and `-Ptype`, cut to its upper half.
- `./gradlew demoReel` is the older film, from `box/src/reel`, into `build/reel/demo.mp4`. It takes
  over the screen and plays out loud; `-Psilent` never presses Play.

## Layout

Gradle modules, from the bottom up; dependencies run one way only:

- `core` is everything from `session` down, plain Java with no JavaFX.
- `ui` holds the JavaFX views the box and the studio share: `controls`, and in `io.groovebox.ui`
  the scope, the engine page and the box's colours (`Look`).
- `box` is the groovebox app, its packaging, the film, the shots and the reel. Its tasks start
  the box in the root folder, where it looks for `samples` and `loops`.
- `live-dsl`, `live-engine`, `live-host` and `studio` are the Kotlin live-coding studio: the
  DSL, the engine bridge, the script host and the editor; `./gradlew :studio:run` opens it and
  plays out loud on Play, `--args=--fake` runs it silently on fakes and `--args=--silent` on
  the real compiler with a fake engine.
- `bench` measures dropouts while scripts recompile. It never runs in `test`: run
  `./gradlew :bench:benchAll --args="--prewarm --only zgc-8"` (see `bench/README.md`); it plays to
  the audio device at a gain of 0, so nothing is heard.

Packages under `io.groovebox`, from the bottom up:

- `model` holds records: notes, tracks, the song.
- `audio` holds the engine, the live renderer and samples.
- `synth` holds the novasaw synth, the effects and their params.
- `livecode` turns mini-notation code into a drum grid.
- `midi` reads MIDI files and drives an external MIDI output.
- `session` is the jam with no UI: `Session`, `Playback`, the tracks, the demos `DemoJam`,
  `HipHopJam` and `DancehallJam`, `JamConfig` and `Sounds`.
- `controls` holds the JavaFX knobs and the theme.
- `ui` holds the scope and the engine page, which reads a jam through `session.EngineSource`.
- `app` is the box itself.
- `live` and below are the studio's, in Kotlin.
- `studio` is the live-coding studio's window. Its packages, from the bottom up: `script` (the text,
  its tracks and its file), `score` (the bands of notes), `mixer` (the pads and faders), `knobs`,
  `completion`, `session` (the script as it is evaluated and played, with no window, so it is
  tested without one) and `editor`, which puts them around the code.

JavaFX belongs to `controls`, `ui`, `app` and the studio. Everything from `session` down is plain Java, so it can
be tested without a window.

## Conventions

- Comments are prose that says why, in the voice of the code around them. Each public type gets a
  Javadoc paragraph.
- A fix comes with a test that has been seen red: take the fix out, watch the test fail, put the
  fix back.
- Sound has to change the moment a knob turns. The audio thread reads params as whole records
  through a volatile field, so a change publishes a new record. Build it with the `with…`
  methods: they keep derived fields such as the unison gain and the resonance compensation in
  step with the field that changed.
- `SynthParams` keeps what the knobs were set to. What actually sounds is decided where the
  sound is made: `oscillators()`, for instance, gives a sine one oscillator whatever the unison
  knob says.
