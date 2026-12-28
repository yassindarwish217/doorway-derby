# Goal 02 · Engine reliability

14 December 2026 · local changes based on aafa5b0 · [Goal 01 comparison](../baseline/README.md)

## What changed

The controller submits commands and renders engine facts. It handles input routing, the existing 650 ms computer delay and scene changes. Game owns permission checks, turn progression and victory. Immutable monster definitions supply movement, gain and ability rules. Player stores one participant's live state, including stationed monsters. Board owns placement, deck and activation. Effects resolves each action. Energy handles exact accounting. There is no JavaFX dependency in the engine.

The old unrestricted setCurrent, static deck/roster, global last draw, direct cell effects and arbitrary client-side balance edits are gone. Player is read-only outside the engine package. Old engine callers must migrate to commands and results. The Goal 01 diagnostic source still runs against the original revision using its restore script. The existing JavaFX screens, local/CPU options, shortcuts and rematch remain.

## Public contract

```java
Game match = new Game(Role.SCARER, 28L);
Game.Command roll = match.command(Game.Action.ROLL);
Game.Result result = match.submit(roll);
List<GameEvent> ordered = result.events();
Game.Snapshot checkpoint = match.snapshot();
Game branch = checkpoint.restore();
```

- One writer per match. Different matches can run independently. A command captures a player identity and turn number. Keep that command when queuing input. A new command after handoff belongs to the next player. Restoring creates new identities, so request fresh commands there.
- A result has either a rejection with an empty event list and no card, or an immutable ordered event list and optional drawn card. Check accepted() before consuming events. A rejected command changes neither state nor random streams. Null actors and actions are invalid API arguments. Game.can probes current eligibility. Game.playTurn is the synchronous roll convenience.
- The turn starts at 1. One optional POWER followed by one ROLL. No purchase while frozen. ROLL then thaws and passes without drawing dice. A legal blocked roll consumes the turn. A stale duplicate, wrong actor, unaffordable or second purchase, or either action after victory is rejected. The winning turn stays on its own number. A free ally ability is a landing effect, independent of the optional purchase.
- Event subject is the unique monster name. Before/after are absolute balances for REWARD, LOSS, PAYMENT and TRANSFER, tile indices for movement, stock counts for draws, durations or flags for statuses and turn numbers for TURN/WIN. ROLL.after is the die. Detail names the source, reason or counterparty. Compare ordered events across runs. Player and Card object identity is not a replay key.
- Seed plus side and identical CSV content reproduce the setup. A copyable SplitMix64 generator separates setup, dice and deck shuffles. Snapshot captures both players, all stations, doors, remaining pile, streams, current actor, turn, paid flag, last roll and effects. It can be restored multiple times without rereading files. This is in-memory branching only. Disk formats and user-facing saves belong to Goal 09.

## Rule decisions

| Area | Resolution |
|---|---|
| Movement | Index 0 is bottom left. Odd rows reverse. Dasher doubles or triples for three successful moves. MultiTasker rounds half down or moves normally for two successful moves. A zero step never retriggers a tile. Blocked movement preserves speed charges. |
| Finish | Reaching or crossing 99 stops there, resolving the final door before checking ≥1,000 energy. From an underfunded 99 the next positive move wraps through 0. This removes the exact-roll parity obstacle. A winning action ends the game immediately. |
| Collisions | Only start may be shared. Passing a token is legal. Check every landing and transport stop before writing any movement, payment from a landing, activation, status charge or draw. Occupied destinations and cyclic or off-board routes produce BLOCKED. The roll and ordinary turn clock still count. This replaces unlimited retries. Occupancy derives from positions, separate from resident encounters. |
| Effect order | Validate route, spend movement charge, move, resolve each transport and sock penalty in order, resolve the final tile, tick existing confusion, then check victory and hand off. A route cannot visit an index twice. Card swaps and resets only relocate tokens. |
| Doors | First unblocked visit affects the mover and matching current-role stations. Matching alignment generates rewards. Opposing alignment loses the face value. Shielding the visitor prevents the penalty, station effects and activation. Used doors do nothing. |
| Accounting | Balances range from 0 to Integer.MAX_VALUE. Clamp losses at zero and generated gains at the upper bound using long arithmetic. Only positive door generation gets Dynamo ×2, MultiTasker +200 or Schemer +10. No bonuses on transfers, payments, initialization or penalties. Debit exactly 500 before power execution. An insufficient balance buys nothing. |
| Theft and encounters | Transfer only available energy within recipient capacity, with equal debits and credits. Enemy encounter exchanges balances only when the visitor is richer. Ally triggers the visitor's power for free. Schemer takes up to 10 each from the opponent and all six stationed monsters. Dynamo freezes one next turn. Shields block the next adverse energy loss or transfer, never a purchase, freeze, confusion or relocation. The shield CSV description and instructions now make that scope explicit. |
| Cards | Eight weighted rows yield 24 draws without replacement. Refill on next draw. Shield removes the opponent's shield and protects the drawer. Theft is capped. Swap only from behind. Lucky reset sends the rival to start, otherwise the drawer. Confusion swaps roles for the next two or three individual turns, including skips and blocks. Reapplication refreshes duration without toggling roles. Original roles return at zero. |
| CSV | Unquoted UTF-8 rows, local files first and classpath fallback. Reject bad widths, empty fields, duplicate names, unknown types, invalid roles/booleans, bad counts, bad amounts and out-of-board transports. Limit expanded deck to 100,000 for memory safety. Row errors give source and line. Cyclic routes are guarded during play. |

## Evidence and reproduction

- Build links below point to excerpts. Full machine-specific logs stay local. [Original failing tests](RegressionTest.java.before) and [red log](verification.txt) show four original passes and eight reproduced failures. [Green log](verification.txt) covers their first successful rerun. [Final Maven verify](verification.txt) ran 69 cases with zero failures, errors or skips. [JaCoCo](jacoco.csv) counted 500/513 engine lines (97.47%) and 261/284 branches (91.90%), including ComputerPolicy. These counts exclude JavaFX and the external smoke driver.
- [ReplayTest](../../tests/game/engine/ReplayTest.java) compares all ordered events and observable state for six seeded games, including a branch at turn 20. Seeds 5, 17, 33, 26, 203 and 28 ended on turns 39, 62, 84, 98, 87 and 86, respectively. The fixtures deliberately exercise all four winners and a paid action. They are not a representative balance sample. The independent invariant sweep used seeds 0–63 and action RNG 1842. All 32,000 turns were reached with no invariant failure. None of those randomized games ended before turn 500. No cutoff counted as a win. Completion remains an open issue.
- Native smoke driver launched Main, exercised the CPU delay and locked input, local controls, a seeded full game via R/P accelerators, victory and rematch. [First pass](smoke-seed5.txt) had no purchase. [Second pass](smoke.txt) used seed 28 and double P charged exactly 500 once (1,580 → 1,080). Reviewed [menu](screens/menu.png), [computer](screens/computer.png), [local](screens/local.png), [power](screens/power.png), [winner](screens/winner.png) and [rematch](screens/rematch.png). These are JavaFX scene snapshots. No physical input, user study, responsive redesign or animation verification. Small board labels and rigid sizing remain from Goal 01. JDK 25 native-access and Unsafe warnings came from JavaFX.
- Local macOS arm64, Temurin 25.0.2, release 17, Maven 3.9.12, JavaFX 21.0.11. [Second Surefire run](verification.txt) passed on Temurin 21.0.10. Java 17 runtime and remote CI were not run. No build dependency or workflow changes.

Run from the project root with Maven on PATH. The local run also used `-o -Dmaven.repo.local=<cache>` with the populated temporary cache. Omit those flags for ordinary Maven resolution.

```bash
mvn -B clean verify
mvn -B clean org.jacoco:jacoco-maven-plugin:0.8.14:prepare-agent verify org.jacoco:jacoco-maven-plugin:0.8.14:report
mvn javafx:run
```

For a second test JVM add `-Djvm=/path/to/other/bin/java` to `mvn test`. For the standalone desktop smoke on an Apple Silicon Mac after verify, use Bash with a graphical session. Set CACHE to the Maven repository if using a custom path. Other platforms require their own native JavaFX classifier.

```bash
set -e
OUT=$(mktemp -d)
FX=$(find "${CACHE:-$HOME/.m2/repository}/org/openjfx" -name '*-21.0.11-mac-aarch64.jar' | paste -sd: -)
javac --release 17 --module-path "$FX" --add-modules javafx.controls -cp target/classes -d "$OUT" docs/engine/tools/Smoke.java
java --module-path "$FX" --add-modules javafx.controls -Ddoorwayderby.home="$OUT/profile" -cp "target/classes:$OUT" game.gui.controller.Smoke "$OUT"
echo "$OUT"
```
