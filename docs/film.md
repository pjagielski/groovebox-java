# Producing the README film

The [film](demo.mp4) records the real JavaFX interface and Groovebox audio. A script
operates the controls. FFmpeg adds the cuts, captions, waveform and mix
automation. The [GIF](demo.gif) is a silent selection of shots from the finished MP4.

Use the `filmTake` and `filmCut` tasks in [build.gradle.kts](../build.gradle.kts).
The older `demoReel` task records a different film, takes over the desktop and can
play through the speakers.

## Restore the existing edit

Run the examples in PowerShell from the repository root. Use JDK 25 and FFmpeg
with libx264, AAC, drawtext and ffprobe on PATH. The current edit uses Segoe UI,
Segoe UI Bold and Consolas Bold from `C:/Windows/Fonts`. Cutting existing takes
needs no display. Recording new ones requires a graphical desktop.

**Keep the source footage outside `build/` before running Gradle clean.** Git
does not contain the raw takes. The handoff archive is `groovebox-film-takes.zip`.
On the original workstation look in `out/` for the archive or `build/film-check/`
for the matching takes. Both directories are local. On another machine obtain
the archive from the previous editor. A fresh clone alone lacks the two opening
takes. The older `build/takes/` can contain different performances with the same names.

Use a fresh destination. The tasks overwrite files in their working folder.

```powershell
Expand-Archive -LiteralPath out/groovebox-film-takes.zip -DestinationPath build/film-edit
foreach ($name in 'engine','live','LeadJam','Return') {
    foreach ($ext in 'mkv','wav') {
        if (!(Test-Path "build/film-edit/$name.$ext")) { throw "Missing $name.$ext" }
    }
}
.\gradlew.bat filmCut -Ptakes=build/film-edit
if ($LASTEXITCODE) { throw 'Film export failed' }
```

`filmCut` runs FFmpeg and schedules `filmGif` as a finalizer. Check the build
result even if a GIF exists. To change only the preview, edit the frame numbers
in `filmGif` and run `.\gradlew.bat filmGif -Ptakes=build/film-edit`.

## Cut the short version

`filmShort` makes `demo-short.mp4`, about 30 s for posts, out of `demo.mp4` in the
same folder, so run it after `filmCut`. It opens on the Disco drop and keeps its
high-pass and two bars of low-pass, then two bars of the 303, then the talkbox,
Scatter and engine views to the last card. The shots are film frames in
`filmShort`, each cut on a bar line; a change to the long film can move them.

```powershell
.\gradlew.bat filmShort -Ptakes=build/film-edit
```

## Change the performance

Skip recording for edits to titles, timing, framing or export levels. To change
what happens in the app, edit [FilmTake.java](../box/src/film/java/io/groovebox/app/FilmTake.java)
and record only the affected take in the restored folder. Then repeat `filmCut`.

```powershell
# Choose the relevant line. Each replaces both the MKV and WAV for that take.
.\gradlew.bat filmTake -Ptake=LeadJam -Ptakes=build/film-edit
.\gradlew.bat filmTake -Ptake=Return -Ptakes=build/film-edit
```

| Film time | Input pair | What controls the scene |
|---|---|---|
| 0–4 s | `engine` | Scope, seconds 18–22 of the archived take |
| 4–10 s | `live` | First six seconds of Showcase, drums through pad |
| 10–41.467 s | `LeadJam` | `disco(t)` in seconds at 120 BPM. Pad filter, then pad and lead alone for the lead's unison and a two-bar rising filter, the full band in the mixer for two bars from the drop, then the master filter: high-pass, then low-pass with dub |
| 41.467–76.367 s | `Return` | `daFunk(b)` in beats at 110 BPM. Solo 303, drums, wah, Talkbox, Scatter, Engine and Scope |

Only `LeadJam` and `Return` have recording scripts. Keep the archived `engine`
and `live` pairs together. The caption “Bring your own MIDI” accompanies the
built-in Da Funk notes. The take shows no import. For the same drums when
re-recording, restore the local kit under `samples/da-funk/` (kick, fat-kick,
snare, closed-hat and open-hat WAVs). Without the directory the take uses
the default sounds. Reusing the archived Return pair needs no kit. Da Funk is
not under **Load demo**; the take starts `DaFunkJam` itself and loads that kit.

`FilmTake` opens an invisible stage and drives the app through its controls.
[SilentOutput](../box/src/film/java/io/groovebox/app/SilentOutput.java) supplies the
audio clock without speaker playback. [FilmTape](../box/src/film/java/io/groovebox/audio/FilmTape.java)
records stereo PCM at 44.1 kHz from Play. Each JavaFX snapshot is timed from
`live.playedSeconds()`. A late pulse repeats a frame to keep the video at 30 fps.
Check control IDs and knob indices after UI changes.

## Edit and verify

- [demo.ffscript](../box/src/film/cut/demo.ffscript) numbers inputs in the order
  passed by Gradle. Each video has its own WAV. Before concatenation, volume
  curves use seconds within the take. After concatenation, captions and
  progress marks use film seconds, and the split and GIF shots use zero-based
  film frames.
- For example, 54 s in the film is about beat 23 of Return. After the mixer
  sequence, `daFunk` subtracts eight beats before checking later cues.
- If a scene changes length, update the video and audio trims together
  (1,470 samples per channel per frame), then check the split at frame 1244,
  fades, title windows, progress marks and GIF shots.

```powershell
foreach ($ext in 'mp4','gif') {
    $file = "build/film-edit/demo.$ext"
    ffprobe -v error -show_entries stream=codec_type,width,height,duration,nb_frames -of csv=p=0 $file
    ffmpeg -v error -xerror -i $file -f null -
    if ($LASTEXITCODE) { throw "Decode failed for $file" }
    # For an unchanged rebuild with the same encoder and inputs
    (Get-FileHash $file).Hash -eq (Get-FileHash "docs/demo.$ext").Hash
}
```

The current MP4 is 1280×720, 2,291 frames and about 76.37 s. The GIF is
896×504, 336 frames and 28 s. Watch the master filter and listen across the
pad, the drop at 26 s, the quiet break before Da Funk and the staggered return of drums and wah.
New performances or encoder versions can change hashes. After review, publish
both files together and update the README if its description or runtime changed.

```powershell
Copy-Item build/film-edit/demo.mp4 docs/demo.mp4
Copy-Item build/film-edit/demo.gif docs/demo.gif
git diff --check
git status --short
```
