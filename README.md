# 🎛️ groovebox-java

[![Tests](https://github.com/pjagielski/groovebox-java/actions/workflows/test.yml/badge.svg)](https://github.com/pjagielski/groovebox-java/actions/workflows/test.yml)
[![Package](https://github.com/pjagielski/groovebox-java/actions/workflows/package.yml/badge.svg)](https://github.com/pjagielski/groovebox-java/actions/workflows/package.yml)
![Java 25](https://img.shields.io/badge/Java-25-orange)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**A groovebox in plain Java, with every sound synthesized in code.**

Sixteen pads, a screen and a page of knobs: drums, a supersaw synth with 303-style slides, a loop
slicer and live performance effects. No samples are shipped and no native audio library is used:
Java computes every sample and hands the PCM to Java Sound's `SourceDataLine`.

[![Groovebox playing Disco and Da Funk with live effects and the Java audio engine view](docs/demo.gif)](https://www.youtube.com/watch?v=71gfYQYVhEg)

**▶️ [Watch it with sound on YouTube (1:16)](https://www.youtube.com/watch?v=71gfYQYVhEg)** · **📦 [Download](#-run)** for Windows, macOS
and Linux · 📖 [User guide](docs/user-guide.md) · 💻 [Live-coding studio](#-the-live-coding-studio) · 🔬 [Audio guide](https://pjagielski.github.io/groovebox-java/audio-guide.html)

## 🎹 What's in the box

- 🥁 **Drums:** a sixteen-step sequencer on the pads, with a kit synthesized in code or your own
  WAV files.
- 🎛️ **Novasaw synth:** saw, square or sine with up to seven unison voices, 2-pole, ladder and
  band-pass filters, a filter envelope, accent and 303-style slides.
- 🎼 **MIDI:** import a MIDI file as a track, or send a track to an external MIDI synth.
- ✂️ **Loops:** bring in a WAV or AIFF loop, cut it into slices and play them back in a new order
  from the pads.
- 🎚️ **Mixer:** a fader, mute and solo per track, with drive, delay, reverb, bitcrush and
  sidechain ducking on each channel.
- 🕹️ **Performance effects:** a master XY filter with dub, Beat Repeat, Stutter, Scatter and
  Talkbox.
- 🔬 **Scope and Engine:** watch the stereo output, and follow the mix from the tracks to Java
  Sound, stalls included.
- 🎬 **Showcase and demos:** a live guided tour, and Disco, Hip-hop and Dancehall jams to start
  from.
- 💾 **Sessions:** save the workspace as a YAML file.

| | |
|---|---|
| ![The drum sequencer with the kick's steps on the pads](docs/drums.png) | ![The lead's bar as a piano roll beside its oscillator page, its notes named on the pads](docs/melody.png) |
| ![The box with a drum loop cut into sixteen slices, one to a pad](docs/loop.png) | ![The mixer with track faders, mute and solo controls, and the master channel](docs/mixer.png) |
| ![The live master scope with left and right waveforms, peak meters and a stereo field](docs/scope.png) | ![The audio engine view, from the tracks through the master effects and the limiter to Java Sound](docs/engine.png) |

🔎 Open [Engine](docs/user-guide.md#inside-the-audio-engine) to follow the mix from tracks to
Java Sound and see what happens when the renderer stalls for 50 ms. Click **PCM 16** to
inspect the stereo output in **Scope**.

## 🚀 Run

📦 **Without Java:** download the package for your system from
[Releases](../../releases). Each one carries its own Java runtime.

- **Windows:** unzip `groovebox-windows-x64.zip` and start `Groovebox\Groovebox.exe`. Windows may
  warn about an unknown publisher: choose **More info → Run anyway**.
- **macOS (Apple silicon):** open `groovebox-macos-arm64.dmg` and drag Groovebox to Applications.
  The app is not signed: if macOS refuses to open it, go to **System Settings → Privacy &
  Security** and choose **Open Anyway**.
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

🔬 The [interactive audio guide](https://pjagielski.github.io/groovebox-java/audio-guide.html) zooms in 7,000× on one bar of a
pattern and follows a note from Java code to the speakers, with the real code beside each scene.
**P** starts presenter mode.

## 💻 The live-coding studio

The same engine also plays jams written in Kotlin. The studio is an editor with the notes of each
track over its code and knobs beside it. A change is heard from the next loop, without a stop.

```kotlin
val chords = progression("Am9 Fmaj9 Dm9 E7b9")
val bright = knob("bright", 900, 200..6000)

track("drums") { + s("bd*4"); + s("hh*16").amp("[0.5 0.25]*8") }
track("bass")  { + line("0 ~ 0 3").over(chords, from = A - 36).synth("acid").params("cutoff" to bright) }
```

![The studio with a script playing: the notes of each track over its code, knobs beside it and a row of track pads](docs/studio-knobs.png)

📦 **Without Java:** download it for [Windows](https://github.com/pjagielski/groovebox-java/releases/latest/download/groovebox-live-windows-x64.zip),
[macOS (Apple silicon)](https://github.com/pjagielski/groovebox-java/releases/latest/download/groovebox-live-macos-arm64.dmg) or Linux
([deb](https://github.com/pjagielski/groovebox-java/releases/latest/download/groovebox-live-linux-x64.deb),
[tar.gz](https://github.com/pjagielski/groovebox-java/releases/latest/download/groovebox-live-linux-x64.tar.gz)).
It starts as the box does, warnings of an unsigned app and all; the program is called GrooveboxLive.

🛠️ **From source:** `./gradlew :studio:run`.

📖 The [studio guide](https://pjagielski.github.io/groovebox-java/studio.html) builds a jam a track at a time and lists
everything a script can say.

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
