# Goal 11 · Playtest and visual refinement

This goal ran the real JavaFX game on a Mac, captured every screen at several window sizes, played complete matches in all three modes, abused the controls, crashed a match on purpose and looked for slowdowns and leaks. Three visual refinement passes followed, each checked against new captures.

**What kind of evidence this is.** Every run here is a scripted run of the real application (`Main`'s scenes, controls and engine), driven by [PlaytestCheck](tools/PlaytestCheck.java). Key presses and clicks are synthetic JavaFX events sent through the real scene graph, not operating system input. No person played these matches. Human seats were played by the Medium advisor pressing the same keys a person would. Visual findings come from looking at the captured images, not from reading the source.

## How to reproduce

Use a desktop session, Java 17 or newer and JavaFX 21. Set `FX` to the JavaFX lib directory, or the base, controls and graphics JARs joined with `:`. Run `mvn clean verify` first so `target/classes` is current.

```sh
FX=... sh docs/playtest/check.sh pass3 all
```

Phases can also run alone: `tour`, `matches`, `stress`, `recovery` (crash, then relaunch) and `leak`. Each launch gets its own profile under `target/playtest/home-*` through `-Ddoorwayderby.home`, so the real `~/.doorwayderby` is never touched. Output goes to `target/playtest`: PNG captures, `capture-matrix.csv`, `matches.csv`, findings files and heap histograms. The raw runs (about 820 MB of PNGs, a JFR recording and histograms) stayed out of Git; this folder keeps a curated, compressed gallery and the small CSV summaries in [data](data).

## Environment

- macOS on Apple silicon, one built-in display, 1470×923 logical points at scale 2.0 (836 points tall with the Dock visible).
- JDK 25 (Temurin) running Java 17 bytecode, JavaFX 21.0.11, Maven 3.9.12 offline.
- Sound muted during runs, because the drivers cannot listen. Mute is still toggled and checked.

## Screen and size matrix

528 captures over five tour runs. Sizes 1280×720, 1366×768, 1440×900 and 1920×1080 are logical captures of the scene at that size. 1920×1080 is larger than this display, so it is a logical capture only. Native window captures at 1280×720, 1366×768, 1440×895 and 1470×895 and a native fullscreen capture at 1470×923 used the real stage. HiDPI was checked with 2× captures. The window was also resized to the 1080×612 minimum. [Full matrix](data/capture-matrix.csv).

| State | Sizes covered in the final pass |
|---|---|
| Home (first launch, with Continue, after a crash) | all four, 2× |
| Mode, monster and opponent selection (Classic, Strategy, Quick, local) | 1280, 1366, 1920 |
| Guided tutorial (replaced by the lessons, `check.sh <pass> lessons`) | all four |
| Fresh match (Classic, Strategy, Quick) | all four |
| Mid-game, crowded board (76 of 77 cells used, two statuses) | all four, plus 1080×612 |
| Card reveal, power use, Strategy hand, match history, legend | 1280, 1440, 1920 |
| Pause, settings, statistics, achievements (empty and filled) | all four |
| Game over for every played match | all four |
| Help, legend, credits | all four |
| Native windows and fullscreen | 1280, 1366, 1440, 1470, fullscreen |

The driver also flags automatic issues on every capture: a label whose shown text is cut short of its real text, or a visible control outside the window. All five tours ended with zero automatic issues; every remaining finding came from looking at the images.

## Refinement passes

### Pass 1 · what the first 94 captures showed

| Problem seen | Fix | Before | After |
|---|---|---|---|
| The `%` sign in statistics and settings was clipped by the System bold font. | Figures use a font with a whole `%` glyph. | [before](screens/passes/p1-percent-before.png) | [after](screens/passes/p1-percent-after.png) |
| The shared action console never said whose turn it was. In local play, and while the computer moved, Move and Brake sat under the last human's name. | The console now names the actor: "Your turn", "Ben's turn", "Hard CPU rolled 4". | [before](screens/passes/p1-console-before.jpg) | [after](screens/passes/p1-console-after.jpg) |
| Statistics showed 0% for classes never played, which reads as "always loses". | Unplayed rows show a dash, read aloud as "not played yet". | [before](screens/passes/p1-statistics-before.jpg) | [after](screens/passes/p1-statistics-after.jpg) |
| At 1920×1080 the side rails stayed narrow, leaving small type and empty gutters. | Windows 1600 wide or more get wider rails, taller player cards and larger type. | [before](screens/passes/p1-wide-before.jpg) | [after](screens/passes/p1-wide-after.jpg) |

### Pass 2 · menus and dialogs on large windows

Home, setup, settings, help, credits, the legend, results and in-match dialogs kept their 1280 size on a 1920 window and looked lost in the middle. They now scale up with the window, to at most 125%, and never past the window edge. The first try left Home stretched to the full height; a second capture caught that, and the menu now keeps its preferred size.

| Before | After |
|---|---|
| [home](screens/passes/p2-home-before.jpg) | [home](screens/passes/p2-home-after.jpg) |
| [setup](screens/passes/p2-setup-before.jpg) | [setup](screens/passes/p2-setup-after.jpg) |
| [pause](screens/passes/p2-pause-before.jpg) | [pause](screens/passes/p2-pause-after.jpg) |

### Pass 3 · results screen

The results table did not show who won except in the heading, and at 1280×720 the logo pushed the table against the bottom edge. The winner's column now carries the finish flag in gold (read aloud as "winner"), values are centered in fixed columns, and the logo is dropped when the window is under 800 points tall. [Before](screens/passes/p3-results-before.jpg), [after](screens/passes/p3-results-after.jpg).

The [final gallery](screens/final) holds the post-pass captures for each state, including the native fullscreen window and a 2× crop.

## Complete matches

All at normal 1× animation with sound muted. Each match was replayed afterwards from its saved commands on a fresh engine; every one produced the same events and final state, so no event was duplicated or dropped. [CSV](data/matches.csv).

| Match | Seed | Winner | Turns | Commands | Seconds |
|---|---|---|---|---|---|
| Classic, two local seats | 11001 | Ben (Schemer) | 64 | 109 | 100.8 |
| Classic vs Easy | 11002 | You (Dynamo) | 95 | 161 | 188.6 |
| Classic vs Hard | 11007 | Hard CPU (Dynamo) | 41 | 66 | 79.1 |
| Strategy, two local seats | 11003 | Ana (Schemer) | 60 | 109 | 89.2 |
| Strategy vs Medium | 11004 | Medium CPU (Dynamo) | 62 | 113 | 131.4 |
| Quick Match, two local seats | 11005 | Ben (Dasher) | 38 | 71 | 71.7 |
| Quick Match vs Hard | 11006 | You (Dasher) | 30 | 54 | 68.5 |

Friction noted: the Classic match against Easy ran 95 turns and over three minutes, the long tail Goal 10 already measured for Easy. Quick Match is about a minute, Classic and Strategy about one and a half to two.

## Abuse, stress and recovery

23 checks, all passed in the final run:

- Tab reaches every Home control in reading order, and the focused Play button shows its focus ring ([capture](screens/final/keyboard-home-focus-1280x720.jpg)); Enter opens setup, Escape returns.
- 25 rapid Roll clicks make one command. Input during an animation is refused. A held R rolls once. Illegal Move, Brake, Power and card keys change nothing and raise no error dialog.
- Escape pauses mid-animation and the animation waits. Nine Escapes leave one pause dialog. Reduced motion turned on mid-turn finishes the beat at once. F skips an animation and repeated F is harmless. Mute toggles from pause.
- Restarting while Hard is thinking builds a new match; the abandoned match gets no computer action, and the new one holds only its own decisions. Leaving for Home stops the computer thinking.
- 30 complete Quick matches alternating Play again and Home, through the real buttons: no slowdown (746 ms for the first ten, 612 ms for the last ten, reduced motion) and heap after GC flat at 57–66 MiB. [Cycle times](data/rematch-cycles.txt).
- Crash recovery: the process was halted during Hard's turn in Strategy on turn 16. On relaunch Home offered Continue, the match resumed at its last autosave with an identical state, finished (Hard CPU, 70 turns) and replayed exactly.

### A real leak, found and fixed

The first 30-match run showed the heap growing. A JFR old-object sample traced it to the autosave queue: every finished match queued a save whose closure held the whole match controller, and saves arrived faster than the single writer drained them. Autosave now coalesces to the latest snapshot, and the finish task captures only the match id. Live labels after five finish-and-home cycles went from 1,994 (before) to 334 (after, baseline 335).

## Regression checks

`mvn clean verify`: 448 tests, 0 failures, coverage gate met. The earlier native drivers were rerun on isolated profiles after the UI changes, and all passed: BoardCheck (both full games, fullscreen, 2×), MotionCheck frames (animated turns at median 16.7 ms, p95 17.3 ms per pulse) and quick, ModeCheck matrix (all 12 mode and opponent configurations) and screens, and all three launches of the Goal 09 progress walk-through including damaged-file recovery.

## What was not tested

- No person played the game. Fun, pacing and clarity for a new player are not measured.
- Input was synthetic JavaFX events, not OS-level mouse and keyboard, so IME, trackpad and real pointer behavior are unverified. In the focus capture Achievements also looks highlighted, most likely hover from the real pointer resting over the window.
- One Mac display at scale 2.0. No external monitor, Windows or Linux, other DPI scales, or a Java 17 runtime. 1920×1080 was checked only as a logical capture.
- Audio was muted; sound timing and mix were not heard.
- Easy's long Classic games and Quick's first-seat edge, reported in Goal 10, are unchanged.
