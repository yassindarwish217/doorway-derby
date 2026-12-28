# Goal 07 · Sound and turn playback

Open **Settings** from Home or the pause menu. Choose 0.5×, 1×, 2× or 4×. Press **F** or click **Skip FX** to finish the current command. Reduced motion presents the result immediately and keeps the die, route choice, card text, statuses and history available. Esc, History, Cards and cell inspection pause playback. Master, music, effects, mute, speed and reduced motion are stored in `~/.doorwayderby/playback.properties`. Set `-Ddoorwayderby.home=folder` for an isolated profile, saves and statistics included.

## What happens during a command

1. The controller validates and submits a command once. The match record keeps all accepted events, including station energy changes.
2. [TurnPlayback](../../src/game/gui/view/TurnPlayback.java) sequences those events on one JavaFX clock. Racer portraits travel on a separate layer. A normal move follows consecutive cell coordinates. A transport, reset or swap connects the recorded endpoints directly. Paired swaps share a beat. Station credits in a chain steal are grouped on the meter.
3. During playback, the controller refuses further human commands and postpones computer decisions. Pause preserves the remaining time. Skip and reduced motion share the final refresh with full playback. Closing a match cancels its transition, callbacks, pending decisions and queued sound effects.
4. [Sound](../../src/game/gui/sound/Sound.java) mixes mono 22,050 Hz, signed 16-bit PCM on a daemon thread. It crossfades the two themes, limits simultaneous cues and ramps channel changes. Missing audio output leaves the board and controls usable.

## Music and effects credits

*Night Shift* (menu) and *Brass Run* (race) are original melodies and arrangements written for Doorway Derby with OpenAI Codex. [Score.java](../../src/game/gui/sound/Score.java) defines both themes, the bass line and instrument envelopes. All interface and game cues use original synthesis in the same project. No outside recordings, sample libraries, music tracks or sound fonts were used. The audio is part of the project source with no separate third-party audio license.

## Desktop evidence

| Scene size | Captured frames |
| --- | --- |
| 1280 × 720 | [Settings after relaunch](screens/settings.png), [pause](screens/paused.png), [door illumination](screens/door.png), [victory](screens/victory.png) |
| 1366 × 768 | [Rolling](screens/rolling.png), [card reveal](screens/draw.png) |
| 1440 × 900 | [Free power from a station](screens/power.png) |
| 1920 × 1080 | [Two racers swapping](screens/swap.png) |

The screenshots use the real JavaFX scene root rendered at the indicated logical sizes.

## Reproduce

Use a desktop with Java 17 or newer and JavaFX 21. Set `FX` to the SDK lib directory or the platform-specific base, graphics and controls JARs joined with the platform path separator. These commands use a Unix classpath.

```sh
mvn clean verify
mkdir -p target/motion
javac --release 17 --module-path "$FX" --add-modules javafx.controls \
  -cp target/classes -d target/motion docs/motion/tools/*.java
java --module-path "$FX" --add-modules javafx.controls \
  -Ddoorwayderby.home=target/motion/profile -cp target/classes:target/motion \
  game.gui.controller.MotionCheck target/motion frames
java --module-path "$FX" --add-modules javafx.controls \
  -Ddoorwayderby.home=target/motion/profile -cp target/classes:target/motion \
  game.gui.controller.MotionCheck target/motion quick
java -Ddoorwayderby.home=target/motion/listen -cp target/classes:target/motion \
  game.gui.sound.Listen target/motion/preview.wav
```

[MotionCheck](tools/MotionCheck.java) launches Main, fires controls, samples JavaFX pulses and compares four full runs of Classic seed 64 with an independent engine instance. It compares visible labels, token counts, spent tiles and racer state after each command, checks History periodically and excludes wall-clock time. The `frames` argument adds legal snapshots from seeds 0 and 1 plus CPU cancellation. `quick` omits the four complete runs. The second launch should print `Loaded 51/27/63/true/true/2×`. [Listen](tools/Listen.java) renders 17 seconds of both themes and the effects through the same mixer without requiring a device.
