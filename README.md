# 🎛️ groovebox-java

A groovebox in plain Java: sixteen pads, eight knobs and a screen, with every sound synthesized
in code. JavaFX for the box, Java Sound for the output. No samples, MIDI files or native audio
libraries are shipped.

🔊 Synthesis, sequencer timing, sample playback and effects are implemented in plain Java,
using only core Java APIs for audio: PCM buffers and Java Sound's `SourceDataLine`.

🚧 Work in progress.

![The box with a drum loop cut into sixteen slices, one to a pad](docs/loop.png)

Sequence drums, play synths, import MIDI and slice audio loops. Mix tracks with effects,
mute and solo, then perform with the master XY pad, Beat Repeat, Stutter and Talkbox. Save your workspace
as a YAML session.

![The drum sequencer with the kick's steps on the pads](docs/drums.png)

![The synth piano roll with notes named on the pads](docs/melody.png)

![The mixer with track faders and master performance effects](docs/mixer.png)

## 🚀 Run

Needs JDK 25 (Gradle fetches one if it is missing).

```sh
./gradlew run
```

To get started, just choose **File → Load demo** to load a ready-to-play demo session,
then press **Space**. Press **Space** again to stop.

📖 See the [user guide](docs/user-guide.md) for controls, MIDI and audio imports, session files,
custom drum kits and configuration examples.

🔬 The [interactive audio guide](docs/audio-guide.html) zooms in 7,000× on one bar of a
pattern and follows a note from Java code to the speakers, with the real code beside each scene.
Open the HTML file locally in a browser; **P** starts presenter mode.

## 🛠️ Built with

- ☕ **Java 25** — synthesis, sequencing and effects written in Java.
- 🎨 **JavaFX 25** — desktop interface and controls.
- 🔊 **Java Sound** — audio output and MIDI support.
- 💾 **SnakeYAML Engine** — YAML session files.
- 🧪 **Gradle + JUnit 5 + GitHub Actions** — builds, offline audio tests and CI.

## 🧪 Test

```sh
./gradlew test
./gradlew uiGestureTest
```

The offline suite needs no audio device. The JavaFX gesture check needs a display and plays
no audio. GitHub Actions runs both checks.

## 📄 License

MIT
