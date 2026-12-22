# Decisions, limitations and future work

## Engineering decisions

| Decision | Alternatives considered | Why |
| --- | --- | --- |
| **Keep Java, JavaFX and Maven; compile for release 17.** | Move to a game engine or a web stack. | The brief asked for a recognizably improved version of the existing Java project. Release 17 keeps it runnable on the oldest current LTS; it is verified on Temurin 17.0.21 and 25.0.2. |
| **One engine entry point: `Game.submit(Command)`.** | Let the UI call engine setters, as the original did. | The original UI enforced rules by disabling buttons, so the engine accepted a second power, moves after victory and an unrelated actor. One validated entry point fixes all of them and serves people, computers, the simulator, saves and tests alike. |
| **Commands carry actor and turn; rejection is atomic.** | Check only the action type. | Double key presses, clicks during animation and late computer answers become harmless rejections instead of race conditions. A rejected command changes nothing, including the random streams. |
| **Structured events instead of before/after diffs.** | The UI compares state before and after a turn. | The original inferred what happened and mislabelled payments. Events give one ordered truth to the animation, the history panel, statistics and the simulator's audit. |
| **Separate seeded streams for dice and deck; full snapshots.** | One `java.util.Random`, or none. | Deterministic replay, byte-identical simulation reports, exact save verification and hidden-information-safe planning copies. |
| **Rules as an immutable, validated record.** | Constants in code. | Every number is named, every mode is one value, experiments override rules from the command line, and a test pins the exact differences between modes. |
| **Keep the CSV content system.** | Hard-code content. | It was part of the original design and makes the cast and board editable. Loading was hardened with line-level validation. |
| **Classic fixes the endgame with a finish recharge.** | Cheaper targets, fewer penalties. | Price and target sweeps only moved the stall. Recharging on cell 99 ends every match naturally and still lets the rival interfere. |
| **Computer players think on a planning copy.** | Give them read access to the live game. | Guarantees they cannot see future dice or the deck order, which a test checks on 60+ real positions. |
| **Hard uses paired Monte Carlo with a 2-standard-error gate.** | Pick the better sampled mean; deeper hand-written heuristics. | The naive version lost to Medium because of the winner's curse. The gate made sampling a strict improvement. |
| **Computer thinking on a daemon thread with cancellation.** | Compute on the JavaFX thread. | Keeps the UI responsive (0.18 ms probe while Hard thinks) and stale answers cannot touch an abandoned match. |
| **Event-sourced saves verified against a snapshot.** | Serialize objects. | A save is small, readable and checked: restore must reproduce the snapshot exactly, or the save is refused with a reason. |
| **Original art from an image model, original music from code.** | Stock packs, free asset sites. | No third-party licenses to track; provenance and prompts are recorded in [factory](factory/README.md). |
| **No frameworks beyond JavaFX and JUnit.** | DI container, event bus, logging library. | The codebase (about 8,400 lines of production Java) is small enough that constructors and method calls stay easier to read and explain. Errors go to standard error with a clear message. |
| **Script-only Maven Wrapper with a pinned checksum.** | Commit `maven-wrapper.jar`. | No binary in Git; the downloaded Maven is verified against its SHA-256. |
| **jpackage with JavaFX linked into the runtime image.** | A fat JAR, or JavaFX on the class path. | The app starts with JavaFX as proper modules (no "unsupported configuration" warning) and needs no Java installed on the player's machine. |
| **Renamed to Doorway Derby (15 December 2026).** | Keep the earlier working title. | The old title was close to an existing company trademark. The profile folder moved to `~/.doorwayderby`; on first start the game copies an existing profile from the old `~/.doordash` folder, which is left in place as a backup. Java packages (`game.*`) never carried the name, so none were renamed. |

## Known limitations

**Balance** (details in [BALANCE.md](BALANCE.md))
- Classic matches between two Easy players finish within 150 turns 98.8% of the time, just under 99%, and Easy's Dasher wins 53–56% ([update](balance/easy-and-quick.md)).
- Strategy and Quick slightly favor the Laugher team (Scarer 45–48%).
- All balance and difficulty numbers are computer against computer. No human players have been measured.

**Testing and verification**
- No human playtest. Interactive checks used synthetic JavaFX events in the real application, not operating-system input ([playtest](playtest/README.md)).
- Verified on one Mac (Apple silicon, one display at 2× scale). Windows and Linux builds are documented but **not tested**. 1920×1080 was checked as a logical capture, not on a physical 1080p monitor.
- Sound was checked through an offline render and a running Java Sound line; the drivers ran muted.
- JaCoCo measures the engine and AI (97.1% of lines). The JavaFX packages are covered mainly by the native drivers in `docs/*/tools`, which JaCoCo does not instrument.

**Product**
- One save slot. A resumed match against Hard may choose differently than the uninterrupted one would have, because Hard's search has a wall-clock limit.
- Larger-text mode does not scale every control.
- `GameController.shown` is a static field kept as a hook for the desktop check drivers.
- The macOS app is not signed or notarized, so another Mac shows a Gatekeeper warning on first open (Control-click, then Open).
- The app bundles a Java runtime for the build machine's architecture (arm64 here). An Intel Mac needs its own build.

## Publishing status

- **License.** No license file, by the owner's choice: default copyright applies, so the code and art can be read but not reused without permission.
- **Signing.** The macOS app is not signed or notarized (that needs an Apple Developer account). On first launch, Control-click the app and choose Open.
- **Continuous integration.** GitHub Actions runs the tests on Java 17 and 21 for every pull request into `main`.

## Future extensions

- **Online or LAN play.** The command and event design already serializes cleanly: a match is a seed plus commands.
- **Replays.** Saves already hold every command; a replay viewer needs only a timeline control.
- **Stronger Hard level.** A better playout policy, or an evaluation learned from the simulator's millions of positions.
- **Balance follow-ups.** The slight Laugher advantage in Strategy and Quick Match.
- **More content.** New monsters and boards are CSV rows plus one `Monster` subclass for a new power.
- **Accessibility.** Screen-reader labels exist for portraits and status symbols; a colorblind palette option and full text scaling would go further.
- **Distribution.** Signed builds for macOS, Windows and Linux from a CI matrix using `packaging/package.sh`.
