<p align="center">
  <img src="assets/factory/wordmark.png" alt="Doorway Derby" width="560">
</p>

<p align="center">
  <b>A two-player race through a monster factory, built in Java 17, JavaFX 21 and Maven.</b><br>
  Reach the last cell of a 100-cell board with enough energy to clock out, before your rival does.
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="#how-to-play">How to play</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#measured-results">Results</a> ·
  <a href="docs/README.md">All documentation</a>
</p>

<p align="center">
  <img src="docs/media/gameplay.gif" alt="The first seven turns of a Classic match against the Medium computer, recorded from the running game" width="720">
</p>

Doorway Derby is a turn-based board game for one player against the computer or two players on one keyboard. It started as a Java course project with a CSV-driven engine and a basic JavaFX screen. Over twelve milestones it was rebuilt into a complete game: a deterministic engine with structured events, three game modes, three computer opponents that play by the same rules as a person, an original illustrated art style, animation and synthesized music, six playable mini lessons, saves, statistics and achievements, a headless balance simulator and 518 automated tests.

Every number in this README comes from a run recorded in [docs](docs/README.md). Where a target was missed, it says so.

## Screenshots

All captures are from the running application ([gallery](docs/playtest/screens/final), [capture matrix](docs/playtest/data/capture-matrix.csv)).

| Home | Choose a monster and mode |
| --- | --- |
| ![Home screen with the Doorway Derby logo, the eight monsters and the main menu](docs/playtest/screens/final/home-first-1280x720.jpg) | ![Setup screen with mode cards, monster picker and opponent choice](docs/playtest/screens/final/setup-classic-1280x720.jpg) |
| **Mid-game, Classic** | **Card reveal against Hard** |
| ![A Classic match in progress with both player panels, the board and the action console](docs/playtest/screens/final/tour-mid-1440x900.jpg) | ![A card reveal during a Quick Match against the Hard computer](docs/playtest/screens/final/quick-hard-card-reveal-1280x720.jpg) |
| **Learn to Play: a mini lesson** | **Results** |
| ![A mini lesson on the real board that explains the choice just made](docs/playtest/screens/final/lesson-1280x720.jpg) | ![The game over screen with the winner's column highlighted](docs/playtest/screens/final/game-over-1920x1080.jpg) |
| **Statistics** | **Pause** |
| ![Statistics screen with per-class and per-mode records](docs/playtest/screens/final/statistics-1440x900.jpg) | ![Pause menu over a running match](docs/playtest/screens/final/pause-1366x768.jpg) |

**Before and after.** The same kind of mid-game moment in the [original game](docs/baseline/screens/computer-mid.png) and [now](docs/playtest/screens/final/tour-mid-1440x900.jpg); the original [home screen](docs/baseline/screens/menu.png) and the [new one](docs/playtest/screens/final/home-first-1280x720.jpg).

## Features

- **Three modes on one engine.** Classic, Strategy (each racer holds one public card and chooses between a power, playing the card or trading it) and Quick Match (about 3 to 5 minutes).
- **Eight original monsters in four classes**, each with a passive ability and an active power. Pick one for each seat or draw at random.
- **Local two-player and three computer levels.** Easy follows simple rules and makes mistakes, Medium evaluates a race model, Hard samples 400 futures per option on the real engine. All three see only what a person sees.
- **A real decision every turn.** When a roll offers two routes, move the full distance or brake one cell early to take a better tile.
- **Animated turns** for dice, movement, doors, energy, cards and statuses, with pace control, skip and reduced motion.
- **Original music and sound effects**, synthesized in Java Sound, with master, music, effects and mute controls.
- **Learn to Play**: six mini lessons of under a minute each, where you decide, see why it worked and try again, plus an optional practice match with hints. How to play is one screen, with the full rules one button away.
- **Save and continue.** Autosave after every turn, crash recovery, a checked restore and protection against damaged files.
- **Statistics and 16 achievements**, stored offline in `~/.doorwayderby`.
- **Responsive screens** from 1080×612 up to 1920×1080 and fullscreen, keyboard play throughout and larger-text mode.
- **Headless balance simulator** that runs tens of thousands of seeded matches and writes JSON and Markdown reports.

## Quick start

You need a **JDK 17 or newer** (tested with Temurin 17.0.21 and 25.0.2). Nothing else: the Maven Wrapper downloads Maven 3.9.12, and Maven downloads the JavaFX 21 libraries for your operating system.

```bash
git clone https://github.com/yassindarwish217/doorway-derby.git
cd doorway-derby
./mvnw javafx:run
```

On Windows use `mvnw.cmd javafx:run`. `bash run.sh` does the same as the command above.

| Task | Command |
| --- | --- |
| Run the game | `./mvnw javafx:run` |
| Build, run all tests and the coverage gate | `./mvnw verify` |
| Tests without the JavaFX window checks (headless machines) | `./mvnw verify -Ddoorwayderby.fxSmoke=false` |
| Coverage report | open `target/site/jacoco/index.html` after `verify` |
| Balance simulation (example) | `java -cp target/classes game.sim.BalanceSimulator --rules CLASSIC --design matrix --roster both --blocks 16 --seed 1000000 --strategy MEDIUM --out target/sim` |
| Native macOS app and DMG | `bash packaging/package.sh` (app) or `bash packaging/package.sh dmg` |

Your profile (settings, save, statistics) lives in `~/.doorwayderby`. Start the game with `-Ddoorwayderby.home=<folder>` to use another folder. Saves from before the rename are copied over from `~/.doordash` automatically. The [release guide](docs/release/README.md) covers packaging, Windows and Linux builds and exactly which platforms were tested.

## How to play

Two racers, one Scarer and one Laugher, start on cell 0 and take turns. **Win by standing on cell 99 with the mode's energy target** (1,800 in Classic and Strategy, 1,100 in Quick Match).

1. **Before rolling** you may spend 350 energy on your class power, once per turn.
2. **Roll** the die. Your class turns the face into a distance.
3. **Move or brake.** If stopping one cell short lands on a different tile, choose: M moves the full distance, B brakes.
4. **The tile acts.** A fresh door of your team pays energy, the other team's door costs energy, and a used door is spent. Belts carry you forward, warning signs send you back and cost 100. A gold tile draws a card. A friendly monster's station gives a free power; a rival's station takes the energy you hold above its balance.
5. **At the finish.** Moves that overshoot stop at 99. Short of energy on 99, press R to recharge 150 per turn. Both racers can wait there.

**Cards** swap positions, steal energy, raise a shield (and break the rival’s), confuse both racers (which reverses which doors help them) or slide a racer back 30 cells (12 in Quick Match).

### Monster classes

| Class | Passive | Power (350) | Plays like |
| --- | --- | --- | --- |
| **Dasher** | Moves the die plus one (2–7) | Momentum Rush: triple distance for three moves | Fastest, no door bonus. Brake for energy, then sprint. |
| **Dynamo** | Collects 150% from matching doors | Freeze: the rival skips their next turn | Big rewards from fresh doors. Save a freeze for the finish. |
| **MultiTasker** | +175 per matching door, moves 1/2/3/3/4/5 | Focus: the full die for two moves | Slow and efficient. Build a reserve, then speed up. |
| **Schemer** | +30 per matching door | Chain Steal: take up to 125 from the rival and 15 per station | Delays a rich rival. A shield blocks the theft. |

Classic numbers. Strategy and Quick Match keep the Dasher table they were tuned with (see [modes](docs/modes/README.md)).

### Modes

| Mode | Target | What changes |
| --- | ---: | --- |
| Classic | 1,800 | Cards resolve when drawn. |
| Strategy | 1,800 | Each racer keeps one face-up card. Before rolling choose one action: power, play the card, or trade it for 80 energy. |
| Quick Match | 1,100 | Every move adds two steps, reset cards cost 12 cells, and whoever goes second starts with 125 extra energy. Matches take about 36 turns. |

### Controls

| Key | Action | Key | Action |
| --- | --- | --- | --- |
| R | Roll, skip a frozen turn or recharge | H | Match history |
| P | Use your power | C | Card reference |
| M / B | Move / brake | L | Board legend |
| T | Strategy: play or trade your card | F | Skip the current animation |
| Esc | Pause | F11 | Fullscreen |
| Arrows, Enter | Inspect cells | Tab, Space | Move through and press any control |

Every action also has a button.

## Architecture

```
src/game
├── engine     rules, board, cards, cells, monsters, events, snapshots   (no JavaFX)
├── ai         Easy, Medium and Hard computer players                    (no JavaFX)
├── sim        headless balance simulator and reports                    (no JavaFX)
├── progress   saves, statistics, achievements, mini lessons             (no JavaFX)
└── gui        JavaFX: controller, views, art components, sound
```

- **The engine is the single authority.** The UI, the computer players and the simulator all send the same `Game.Command` (actor, turn, action) to `Game.submit`. A rejected command changes nothing, not even the random streams. An accepted one returns ordered `GameEvent`s, which the UI animates and the simulator audits.
- **Rules are data.** `Rules` is an immutable record with every number named and validated. Classic, Strategy and Quick Match are three instances. Board, cards and monsters load from CSV files with validation.
- **Determinism.** A match is a seed plus commands. Dice and the deck use separate seeded streams, so a match can be replayed, saved as its command list, restored and checked against a full snapshot.
- **Fair computer players.** They think on `Game.planningCopy`, which keeps every visible fact and redraws the hidden ones (future dice, undrawn card order).
- **The UI never decides rules.** `GameController` turns input into commands and runs computer thinking on a background thread. `TurnPlayback` animates the returned events. Stale answers after a restart or Home are discarded.

[Architecture, UML class diagram and game flow](docs/ARCHITECTURE.md) · [Computer opponents](docs/AI.md) · [Balance method and results](docs/BALANCE.md) · [Decisions, limitations and future work](docs/DECISIONS.md)

## Technology

| | |
| --- | --- |
| Language | Java, compiled for release 17 |
| UI | JavaFX 21.0.11 (controls, CSS styling, a `Canvas` rail behind 100 persistent tile nodes) |
| Audio | Java Sound (`javax.sound.sampled`), synthesized at runtime |
| Build | Maven 3.9.12 through the Maven Wrapper, javafx-maven-plugin 0.0.8 |
| Tests | JUnit Jupiter 5.13.4, JaCoCo 0.8.14 with an 85% line gate |
| Packaging | jpackage (macOS app image and DMG verified) |
| CI | GitHub Actions: Java 17 and 21 on Ubuntu, tests, coverage gate, headless simulation |

No runtime dependencies besides JavaFX.

## Measured results

From [docs/quality](docs/quality/README.md) (Goal 10, version 1.0.0; the [later balance update](docs/balance/easy-and-quick.md) is measured separately): 46,080 simulated matches on fresh seeds that were never used for tuning, three modes, every computer level, paired seats and both team rosters. No match was stopped early or counted as a win by a cap.

| Measure | Before (original game) | Version 1.0.0 |
| --- | --- | --- |
| Matches finished within 150 turns | 10.5% (CPU policy, [baseline](docs/baseline/README.md)) | Classic Medium 99.73%, Hard 99.90%, Easy 97.29% |
| Matches still unfinished at 500 turns | 70.7% | 0 of 46,080 (cap 1,000, never reached) |
| Class win rates | MultiTasker won 91.5% of finished games | Classic Medium 42.3–54.2%, Hard 46.9–57.0% |
| First-seat win rate | 47.4% (139 of 293 wins) | Classic 49.5–50.3% |
| Computer levels | one fixed policy | Hard beats Medium 56.9% (95% CI 54.7–59.0) and Easy 79.2% |
| Automated tests | 4 | 450 (518 in 1.1.0) |
| Engine line coverage | 45% (207/460) | engine and AI 97.1% (1,064/1,096), enforced in the build |
| Engine defects reproduced in the audit | 4 critical (payments, collisions, shared static state, illegal actions) | fixed, each with a regression test |

Performance on an Apple-silicon Mac ([perf.json](docs/quality/data/perf.json)): animated turns at 60 FPS (median JavaFX pulse 16.67 ms, p99 17.66 ms), first frame 704 ms after JVM start, heap flat over 40 navigation cycles and 30 rematches, the Hard computer decides in 12.5 ms on average (p95 41.8 ms) on a background thread.

**Targets missed, reported rather than hidden:** Strategy and Quick favor the Laugher team slightly (Scarer 45–48%), and Classic matches between two Easy players finish within 150 turns 98.8% of the time, just under the 99% target. Two other misses of version 1.0.0 were [fixed later](docs/balance/easy-and-quick.md): Easy's Dasher went from 61–65% to 53–56%, and the first seat in Quick Match from 51–54% to 49–50% between equal Easy or Medium players. Details in [BALANCE.md](docs/BALANCE.md).

## Testing

`./mvnw verify` runs 518 JUnit tests and fails the build if the engine and computer players drop below 85% line coverage. They cover every cell of the board, every card and class, energy accounting, illegal and stale commands, seeded invariants across all rulesets and levels, complete matches, save and restore of 90 mid-match states, damaged files, the simulator, and JavaFX smoke tests on the real screens. Native desktop drivers in `docs/*/tools` played complete matches through the real window; see the [playtest report](docs/playtest/README.md).

## Credits and licensing

- **Design and code:** Yassin Darwish. The commit history shows each of the twelve milestones of the overhaul.
- **Art:** the factory hall, monster portraits and logo in [assets/factory](assets/factory) were generated for this project with OpenAI's image generation tool on 15 December 2026 ([prompts and provenance](docs/factory/README.md)). No stock art or external images were used. The app icon is composed from the project's own portrait art by [MakeIcons.java](packaging/tools/MakeIcons.java).
- **Music and sound:** original melodies and synthesized effects in [Score.java](src/game/gui/sound/Score.java) and [Sound.java](src/game/gui/sound/Sound.java). No recordings or sample libraries ([credits](docs/motion/README.md#music-and-effects-credits)).
- **Fonts:** the operating system's default font through JavaFX.
- **Libraries:** OpenJFX (GPL v2 with the Classpath Exception), JUnit 5 (EPL 2.0), JaCoCo (EPL 2.0), Maven and the Maven Wrapper (Apache 2.0).
- **License:** none. All rights reserved: you are welcome to read the code and play the game, but reuse needs the author's permission. See [DECISIONS.md](docs/DECISIONS.md#publishing-status).

Doorway Derby is an independent educational project.
