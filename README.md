# 🎛️ groovebox-java

A groovebox in plain Java: sixteen pads, eight knobs and a screen, with every sound synthesized
in code. JavaFX for the box, Java Sound for the output. No samples, MIDI files or native audio
libraries are shipped.

🔊 Synthesis, sequencer timing, sample playback and effects are implemented in plain Java,
using only core Java APIs for audio: PCM buffers and Java Sound's `SourceDataLine`.

🚧 Work in progress.

[![Groovebox playing Disco and Da Funk with live effects and the Java audio engine view](docs/demo.gif)](docs/demo.mp4)

▶️ [Watch the film with sound (1:16)](docs/demo.mp4) · Hear the **Disco** pad filter open, then listen as the lead grows from one voice to five. In **Da Funk**, follow the 303 as the drums and wah return.

![The box with a drum loop cut into sixteen slices, one to a pad](docs/loop.png)

Sequence drums, play synths, import MIDI and slice audio loops. Mix tracks with effects, mute and
solo. Open **Effects** to perform with the master XY pad, Beat Repeat, Stutter, Scatter and Talkbox.
Save your workspace as a YAML session.

![The drum sequencer with the kick's steps on the pads](docs/drums.png)

![The synth piano roll with notes named on the pads](docs/melody.png)

![The mixer with track faders, mute and solo controls, and the master channel](docs/mixer.png)

![The live master scope with left and right waveforms, peak meters and a stereo field](docs/scope.png)

🔎 Open [Engine](docs/user-guide.md#inside-the-audio-engine) to follow the mix from tracks to
Java Sound and see what happens when the renderer stalls for 50 ms. Click **PCM 16** to
inspect the stereo output in **Scope**.

## 🚀 Run

📦 **Without Java:** download the package for your system from
[Releases](../../releases). Each one carries its own Java runtime.

- **Windows:** unzip `groovebox-windows-x64.zip` and start `Groovebox\Groovebox.exe`. Windows may
  warn about an unknown publisher: choose **More info → Run anyway**.
- **macOS (Apple silicon):** open `groovebox-macos-arm64.dmg` and drag Groovebox to Applications.
  The app is not signed, so the first time right-click it and choose **Open**.
- **Linux:** install `groovebox-linux-x64.deb`, or unpack `groovebox-linux-x64.tar.gz` and run
  `Groovebox/bin/Groovebox`.

🛠️ **From source:** needs JDK 25 (Gradle fetches one if it is missing).

```sh
./gradlew run
```

🎬 Click **[Showcase](docs/user-guide.md#showcase)** for a 44-second live tour with sound.
Choose **Take over** to play along or **Back** to return to your session.

To start on your own, choose a session under **File → Load demo** and press **Space**.
Press **Space** again to stop.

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
