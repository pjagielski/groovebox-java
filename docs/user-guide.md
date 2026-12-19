# User guide

[Back to README](../README.md)

## Showcase

Click **Showcase** in the top bar to hear the disco demo build up over 44 seconds. Watch the
bass, pad and lead join the drums in **Mixer**. The box turns the lead's cutoff knob, plays
the XY pad, Stutter and Scatter, then shows the stereo signal in **Scope**. **Engine** follows
the mix into Java Sound and shows the Java loop that renders each block.

![Showcase in Scope with the tour timeline and Take over button, captured on a silent test output](showcase.png)

- **Take over** keeps the demo playing and hands you the controls. You can also use a knob,
  pad or tab directly. Use **File → Save session as…** to keep your version before going **Back**.
- **Back** returns to your workspace. During the automatic tour, **Esc**, **Space** and
  **Stop** also return immediately. After taking over, **Space** plays and stops the demo as usual.

Starting the tour stops playback of your own session. The demo runs in a separate workspace
using your selected buffer size. When the tour finishes, your edits, undo history and selected
view are still there, with playback stopped.

## What is in the box

- **A step-sequenced drum kit.** The screen shows the whole kit and the pads show the selected
  row's steps. A click cycles a step through its accents and a right-click empties it.
  Choose a sound from **+ drum** to add and select an empty 16-step row. Each row
  has its own tune, level, accent, decay and attack. The disco, house and dancehall patterns
  are a right-click on the drums chip away, and every drum is synthesized unless `samples/` has
  a file for it.

  ![The drum kit on the screen, the kick's steps on the pads](drums.png)

- **Synths written from scratch.** Seven adjustable patches play the melodies. Choose anthem lead,
  wide pad, chords, pluck, sub bass, acid bass or funk. Novasaw combines up to seven detuned
  voices with a second saw, a waveshaper and a resonant filter with its own
  envelope. Its knobs change the sound while it plays. A melody, whether from the demo or a
  MIDI file, shows up as a piano roll of the bar, and each pad holds a sixteenth of it.

  ![The 303's bar as a piano roll beside its filter page, its notes named on the pads](melody.png)

- **Loops, sliced.** `+ loop` brings in a WAV or AIFF recording, plays it in time with the jam
  and cuts it into quarters, eighths or sixteenths, one slice to a pad. Click a pad to give its
  step the next slice, drag one pad onto another, or drag a slice off the waveform. A
  right-click makes the step a rest.
- **A channel per track.** Every track goes through drive, delay, reverb and bitcrush, and
  ducks under the kick as far as you want it to. Each track has its own mute and solo.
- **A compact mixer.** Open **Mixer** in the title bar. Each channel has a volume fader, a dB readout,
  mute, solo and a live peak meter. Extra channels scroll horizontally; the master stays in view. Double-click a
  fader to return to 0 dB. Channel faders and Master can boost by up to +6 dB, and their levels
  are saved with the session. Track meters show the signal before effects, and the master meter
  shows the mix before the output limiter. Master volume and mute control local audio.
  Pick a channel by its name, then **Edit instrument** to return to its pads and knobs.
  Imported MIDI channels also offer **MIDI range…** directly from the mixer.

  ![The compact mixer with track faders and a fixed master](mixer.png)

- **Master effects.** Open **Effects** in the title bar. The XY pad combines filter (left: low-pass, centre: off,
  right: high-pass) and dub (up: more feedback). Click or drag to play both; releasing returns
  them to neutral. **Lock XY** or Enter holds the setting; Escape releases it. Arrow keys move
  either axis, with Shift for finer steps. **Beat Repeat** retriggers events on the beat grid
  at 1/16, 1/8, 1/4 or 1/2. Hold or lock **Stutter** to capture and loop the last 20, 40, 80 or
  120 ms of audio before the master effects. Turn on **Stutter Sync** to choose a sixteenth-note
  triplet (1/16T), an eighth-note triplet (1/8T), an eighth or a quarter note instead. In both
  modes, changing the tempo changes the speed and pitch of the captured audio. When you release
  or unlock Stutter, the live mix returns immediately in millisecond mode or on the next
  quarter-note beat with room for at least one pass in Sync mode.
  **Scatter** rolls for a repeat on each **Step** (1/8, 1/4 or 1/2). The four pads set the chance from
  25% to 100%. **Repeat range** sets the possible subdivisions of a step (2–8×, 2–4× or exactly 2×).
  Fewer subdivisions make longer slices. For example, 1/2 with 2× plays a quarter-note slice twice.
  On a hit, the first slice plays through, then repeats at a stereo position picked for that step.
  Beat Repeat, Stutter, Talkbox and Scatter each have a lock you can also toggle with a right click.
  **Release FX** and Stop clear every lock and release the effects.
- **MIDI in a jam.** `+ MIDI` lets you choose one track, its range and repeat setting from each
  file. Preview it in the overview and piano roll, or use **Listen range** before **Add track**.
  Only that part is added, with its own synth and MIDI channel. Audition pauses a playing jam
  and resumes it when the dialog closes.
  Right-click a track → **MIDI loop...** to edit its source or range while keeping its sound.
  **From bar** and **Through bar** are inclusive: 5–8 plays four bars. For finer boundaries,
  **Start beat** and **End beat** count from zero, with the end exclusive: **3.75–7.75** gives
  a four-beat loop, including a pickup just before bar 2. Decimal commas also work.
  Import keeps the jam's tempo. **Jam length** sets the shared pass length; longer ranges are
  cut at that boundary. With repeat off, the chosen range plays once per jam pass.

Nothing is shipped but code: no samples, no MIDI files, no native libraries.

## Inside the audio engine

![Engine showing four demo tracks, the master signal path and the queue on a silent test output](engine.png)

Load a demo, press **Space** and open **Engine**. Each row shows the signal before that
track's effects. The drum rows share one trace. Use **M** to mute a track in the mixer,
or the arrows to see more tracks when there are more than four.

Click **Master FX** to latch a 600 Hz low-pass filter on the Effects XY pad. Click again to
remove the filter. A locked dub stays in place. The limiter shows its gain in dB. The **PCM 16**
preview shows the stereo output sent to Java Sound, with each trace scaled independently.
**Java** switches between the signal path and the main calls in the render loop.

Click **PCM 16** to open **Scope** while the music keeps playing. Choose **5**, **10** or
**20 ms** to inspect the left and right channels at the same magnification. **Freeze** holds
the waveforms, stereo field and peak meters while the beat indicator keeps moving.
The meters show the actual peaks in dBFS, unaffected by the display's auto gain.

**Render** compares the latest render time with the 11.61 ms of sound in a 512-frame block.
**Active voices** counts the voice slots still playing, including releases. **Live** shows
the estimated fill of the Java Sound queue with the most recent blocks written to it.

Try **Buffer simulation → 2 → 50 ms stall**, then repeat with **8**. The simulation starts
with a full queue and shows 50 ms without writes at 40× slower speed. Two blocks run out
after 23.2 ms. Eight have 42.9 ms left. Playback and the actual buffer stay unchanged.
Click **Live** to return to the device readings. The footer always shows the real output.

## Playing it

During playback, the footer in every view shows **Buffer** (the Java Sound output line's actual
capacity in frames and milliseconds), **Queued** (the estimated duration of the audio waiting in
that buffer), and **Render** (the time to mix, limit and encode the latest block, before writing
it to the output line or the WAV recording). The queue reading covers the Java Sound buffer only.
While stopped, choose **Playback → Audio buffer** to request 2, 4 or 8 blocks for the next Play.
The app starts with 8 blocks selected. A shorter buffer reduces the time audio spends in the queue
and gives the renderer less time to catch up after a stall.

| | |
|---|---|
| Space | play and stop |
| Click a pad | cycle a drum step, sound a melody's note, or pick a loop's slice |
| Right-click a pad | clear a drum step, or make a loop's step a rest |
| Right-click a row in the drum grid | delete the row while stopped. The kit keeps at least one row |
| Right-click a note in the piano roll | delete it, or delete all notes of that length or longer on the track, while stopped |
| Ctrl+Z / Ctrl+Shift+Z | undo or redo while stopped |
| Right-click a chip | another drum pattern, another synth, another recording |
| Up / Down | the drum row above or below |
| Left / Right | turn the page of steps while stopped |
| ‹ / › next to the bar number | go to the previous or next melody bar while stopped |
| Tab or `shift` | the knobs' second page, printed in orange, for drum rows and loops |
| Drag the tempo | half a BPM per step, with Shift held a tenth |

## Running

Needs JDK 25 (Gradle fetches one if it is missing).

```
./gradlew run
```

The box starts with an empty drum grid and no melody tracks. Add MIDI or audio loops, or
write your own drum pattern. The title bar's **File** menu offers **New session** (Ctrl+N),
**Import MIDI...** (Ctrl+I), **Import audio loop...** (Ctrl+Shift+I), and **Load demo**.
**Playback → Play / Stop** also controls the transport. **File → Load demo** replaces the current jam with
one of four demos written in code. **Hip-hop in C minor** is Cm Cm Fm G7 at 92 BPM: short
stabs on every eighth, a driven bass with the kick and a dark lead that says three notes and
leaves the rest to its echo. **Dancehall in G minor** is Gm7 and C9, two bars
each, at 100 BPM: off-beat stabs, a bass that walks with the three-three-two kick and a plucked
lead whose dotted-eighth echo falls on the same three.
**Disco in A minor** is Am9 Fmaj9 Dm9 E7♭9 under a plucked lead - a
two-bar call and response over a quiet low pulse, with a dotted-eighth echo, a pad pumping under
the kick, a sub bass and a disco
beat. Press space to play.

**Da Funk in G minor** is a four-bar reconstruction of the
[Live-coding Recipes theme](https://livecoding-recipes.github.io/remake/2016/04/03/recreating-da-funk.html)
at 110 BPM. Press **Space** and select the **wah** track. Switch between **A · Novasaw**
and **B · WahSynth** beside the tempo, even halfway through a note. Both play the same notes
through the same track effects. B is a fixed reference. Synth edits apply to A and stay
intact while you listen to B. Saving the session keeps both the edits and your A/B choice.
Under it the **303** track plays the acid line
[as programmed on a TD-3](https://www.youtube.com/shorts/Synq17YIdwk): one bar of sixteen
steps with accents and slides. A slide holds the note into the next step and glides there
instead of striking it again. To an external MIDI synth, a slide goes out as overlapping notes.
If you put a kit in `samples/da-funk/`, this demo loads it automatically. Use `kick.wav` and
`fat-kick.wav` for the two kick layers. Without that folder the current kit plays.

### Editing Novasaw

Select a melody and pick a page over the knobs. The four pages follow the sound from the
oscillators to the effects, ten knobs each, so every setting is in sight and a melody has no
shift. Right-click a melody chip and choose **Sound → funk** to try A/B on another track.

| Page | Top row | Bottom row |
|---|---|---|
| **osc** | Wave · Voices · Detune · Sub · Motion | Osc 2 · Level · Vibrato · Rate · Glide |
| **filter** | Cutoff · Res · Env · Accent · Type | Key · Gate · Drive · Shape · Pos |
| **env** | Attack · Decay · Sustain · Release · End | F.atk · F.dec · F.sus · F.rel · Curve |
| **fx** | Delay · Verb · Crush · Duck · Tone | Time · Feedback · Size · Damp · Mode |

- **Sub** blends in a sine an octave below. **Osc 2** sets the second saw's pitch in semitones,
  and **Level** blends it in; at 0 it is off. Try moving it from −5 to −12 to hear the lower
  saw drop to an octave below the main note. **Motion** lets the saws drift against each other.
  **Vibrato** wavers the pitch and **Rate** sets how many times a second.
- **Glide** sets how long a slide takes to reach its note, 60 ms as on a 303. Like a 303 it
  closes in on the note quickly and then ever more slowly. It only acts on notes marked as a slide.
- **filter** is the page to play a 303 from. **Accent** sets how far a note's velocity opens the
  filter. At 0 velocity only changes the volume. At 1 a note at full velocity sweeps the filter
  twice as far as one at half velocity.
- **Type** selects a two-pole low-pass, a ladder low-pass or a band-pass (**Band**). **Key**
  opens the filter further for higher notes, in Hz per semitone. **Gate** sets when the filter
  starts closing. At 50% the sweep turns back halfway through the note.
- **Pos** puts distortion before (**PRE**) or after (**POST**) the filter, **Shape** chooses
  its type and **Drive** its strength.
- **env** holds the volume's envelope over the filter's, so the two can be read against each
  other. **Curve** chooses a linear or exponential filter envelope.
- **End** lets the note ring past its end (**TAIL**) or fades it out inside the note (**FADE**).
  The fade is capped at a quarter of the note. The Da Funk demo sets release to 1442 ms,
  so even the long notes fade over their last quarter and finish before the next attack.
- **Tone** makes the echoes darker or brighter. **Damp** takes the highs out of the room.
  **Mode** chooses how the echoes travel: **Mono**, **Ping-pong** from side to side, **Stereo**
  with each side on its own time, or **Tape**, which wavers a little as it fades.

### Loading a drum kit

**File → Load drum samples folder...** replaces the drum sounds during playback, leaving the
notes and tracks in place. Pick a folder containing WAV files with these names (case does not matter):

| Drum | File names |
| --- | --- |
| Kick | `bd.wav` or `kick.wav` |
| Fat kick | `fbd.wav` or `fat-kick.wav` |
| Snare | `sd.wav` or `snare.wav` |
| Closed hi-hat | `hh.wav`, `closed-hat.wav`, `closed_hat.wav`, or `hihat.wav` |
| Open hi-hat | `oh.wav`, `open-hat.wav`, or `open_hat.wav` |
| Clap | `cp.wav` or `clap.wav` |

The short name takes priority when both are present. Missing sounds are synthesized; a report
shows which files were loaded. An empty, unrecognized or broken kit leaves the previous kit intact.
The chosen kit stays active across new sessions and demos. The optional Da Funk kit only
overrides it for that demo. Opening a saved session restores its drum folder.

## Session files

**File → Save session** (Ctrl+S) writes the entire workspace to a UTF-8 YAML file (`.yml` or `.yaml`).
**Save session as...** (Ctrl+Shift+S) chooses another file; **Open session...** (Ctrl+O)
restores it and leaves playback stopped. A failed open leaves the current workspace intact.
Opening a session starts a fresh undo history.

The document uses nested settings and lists: `session.version`, `master`, `tracks.selected`,
`tracks.items` and `rows`. Notes and drum accents are lists too, with numbers and booleans
written as native YAML values. It keeps track names and order, selection, gain, mute and solo,
MIDI source tracks and exact beat ranges, repeat settings, edited notes, audio loops and their
slice order, every synth and effect parameter, delay synchronization and each instrument's
external MIDI routing. The drum grid includes accents, tuning, envelopes and row effects.
A custom drum kit's folder is also saved.

MIDI, audio and drum samples remain external files, with paths relative to the session file
where possible. Move those files together with the session to keep the project usable.
Edited notes and demo notes are written into the session itself. Existing `.properties`
sessions and older single-MIDI configs can still be opened. Saving an opened properties
file offers a `.yml` destination, keeping the old file intact. Simple YAML configs can use
`file`, `track`, `fromBar`, `bars`, `synth` and `drums`; saving them writes the full session.
`--config` accepts YAML and legacy properties files.

`--record <file.wav>` keeps everything the box plays in a WAV file: the jam, the knobs turned
while it plays, and silence for as long as it is stopped. The file is complete once the box is
closed.
MusicJam's `shape`, `worry`, `dre`, `giorgio` and `insomnia` pattern names are recognized.
Older project-relative MIDI paths are searched from the config's directory and its ancestors,
so the examples under `../musicjam/src/main/resources` can be opened directly.
The old `loops` option belongs to MusicJam's finite playback; this box repeats until Stop.

A jam can also start from a config naming a MIDI file for its melody:

```
./gradlew run --args="--config path/to/jam.yml"
```

```yaml
file: song.mid
track: 1
bars: 2
synth: pluck
drums: disco
```

See [examples/jam.yml](../examples/jam.yml) for a commented starting point. Replace its MIDI path
with your own file; MIDI files are not shipped with the app.

## Testing

`./gradlew test` runs the offline suite without an audio device. `./gradlew uiGestureTest`
checks Master FX mouse and keyboard gestures, including the XY pad and right-click locking.
That additional check requires a display, opens a small window, and plays no audio.

GitHub Actions runs both checks on pull requests and pushes to `main`, using JDK 25 and a
virtual display for JavaFX. Each run uploads the offline test reports as `test-reports`.
The workflow can also be started manually from the Actions tab.
