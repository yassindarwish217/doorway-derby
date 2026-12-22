# Doorway Derby · Goal 01 baseline

14 December 2026 · main `aafa5b08990dd978252702cd1b0349a725ce3448` · [Restore and repeat](REPRODUCE.md)

**707 of 1,000 games were still running after 500 turns.** MultiTasker took 268 of 293 wins (91.5%) on 486 of 2,000 seats. Fix transaction semantics before tuning prices. The advertised price and the amount paid can differ in either direction.

## Same matches followed through each deadline

Each observation shows cumulative finishes / unfinished out of 1,000. The earlier column is a previous claim, not a new measurement. Caps never award wins.

| Individual turns | Earlier finishes | CPU policy on both sides | No voluntary powers |
|---:|---:|---:|---:|
| 60 | 10 | 15 / 985 | 9 / 991 |
| 100 | 64 | 59 / 941 | 37 / 963 |
| 150 | — | 105 / 895 | 87 / 913 |
| 200 | 141 | 149 / 851 | 136 / 864 |
| 500 | 303 | 293 / 707 | 291 / 709 |

| At 500 | MultiTasker | Dynamo | Dasher | Schemer | Mean / median / p95 / max turns among wins |
|---|---:|---:|---:|---:|---|
| Earlier CPU | 285 | — | 2 | — | unknown |
| CPU | 268 | 14 | 7 | 4 | 227.3 / 195 / 452 / 500 |
| No voluntary powers | 264 | 19 | 2 | 6 | 237.7 / 213 / 471 / 498 |

**Reproduced** severe noncompletion and concentrated wins, including without voluntary powers. **Unverified** exact historical counts, seeds and counting convention. An independent [rerun](raw/recheck/summary.txt) produced 14/61/159/327 CPU finishes (298 MultiTasker, 2 Dasher), and 10/33/125/276 without voluntary powers. No sample was discarded. The two-policy difference in the first run is too small to infer a benefit. More than half are censored, so the overall median exceeds 500. Censoring alone cannot prove permanent stalemate.

Local raw games in `raw/matches.csv` · [Summary and ordered matchups](raw/summary.txt) · [Timing](raw/timing.txt). CPU won from seat one 139 times and seat two 154, SCARER 142 and LAUGHER 151. The roster constrains pairings. Neither side has all four classes. These are descriptive counts, with unfinished games excluded from winner shares. The CPU run recorded 6,368 voluntary powers, 32,829 card draws and 3,555 skipped turns. No difficulty levels exist to compare. Card counts alone cannot measure tactical impact.

## Where a turn happens

1. Main opens nonresizable StartView. Side and local/CPU selection create GameController and Game. DataLoader prefers working-directory CSVs, then classpath. Eight monsters, four per role. Game shuffles twice to select opposing players. Six remaining monsters occupy fixed sites. Board expands eight card rows into 24 weighted draws, shuffling again on exhaustion.
2. Constants and Board build the serpentine grid. All 100 mappings checked. Fifty odd doors, ten card cells, five belts, five socks, six encounters and 24 ordinary spaces. GameView flips rows and redraws cell contents. Both tokens begin at 0, though initial Cell occupancy is empty.
3. Buttons and R/P call controller handlers. It guards CPU input, one power per turn and frozen affordability via controls. A 650 ms PauseTransition runs the opponent. It spends at ≥1,500 when eligible then rolls. Game.usePowerup checks 500, applies effect, then writes the balance. Dasher triples movement for three moves, Dynamo freezes, MultiTasker restores normal speed for two moves, Schemer steals from opponent and stationed monsters.
4. Game.playTurn thaws and passes or rolls 1–6. Monster.move wraps modulo 100. Dasher normally doubles, MultiTasker halves with integer truncation. Board calls onLand once. Fresh doors affect mover and matching stationed allies unless shield blocks opposing damage. Transport shifts without another landing, socks also debit 100. Allied encounter grants free ability, richer visitor to an enemy attempts an energy swap. CardCell draws immediately for conditional position swap, shield, theft, reset or temporary role exchange.
5. Board checks collision **after** effects, then on success ticks existing confusion for both and rewrites occupancy. InvalidMoveException leaves the actor in place for a retry. Game switches on success. Controller infers events from before/after state and shared last card. It checks Game.getWinner (player first, position exactly 99 and energy ≥1,000), opens GameOverView or resets action flags. Menu and rematch stop the timer and build fresh screens.

## Reproduced defects and proposed order of repair

[Executable observations](raw/probes.txt) use controlled fixtures. They document today's defects, so a later fix should invert the relevant expectations in proper regression tests.

| Priority | Evidence and cause | Verification for the owning goal |
|---|---|---|
| P0 · 02 | A Dasher rode 6 → 31, leaving a fresh occupied door. A matching Dynamo moving 30 → 31 was rejected yet went 100 → 300, activated the door and replaced its occupant. Board.moveMonster only restores position. CPU retries showed 5,371 occupancy mismatches in 6,448 rejections across all cell types. | Compare full state before/after rejected chains, including draws, counters, allies and occupancy. Specify retry RNG separately. |
| P0 · 02 | A 500 payment cost Dynamo 1,000 and MultiTasker 300 from 2,000. The live [power log](screens/power.png) shows 650 → 0 labeled −500. setEnergy doubles deltas or adds 200/10 even on deductions. A −100 change gave MultiTasker +100, Schemer −90 and Dynamo −200. Stealing 50 gave the victim +150 and recipient +50. | Separate gains from payments, transfers and penalties. Assert ledger totals, floor, shield handling and actual UI deltas for every class. |
| P0 · 02 | Board deck, originals, stationary roster and last draw are static. A second game replaced the first two games' shared deck and roster, retained last draw and allowed the old board to consume the new deck. | Interleave two matches and rematch. Compare each against standalone traces. |
| P0 · 02 | Game accepted a second power while frozen, a power after victory and another turn after victory. Public setCurrent accepts an unrelated monster. Controller flags and disabled buttons provide restrictions. InvalidTurnException is unused. | Enforce actor, phase, skip, retry and terminal state in engine and reject stale submissions. |
| P1 · 03–04 | Even steps from 0 cannot hit odd doors or 99 without a parity change, e.g. a belt, swap or momentum. Passing 99 wraps. Doors deplete. MultiTasker can roll zero movement and gains on losses. The current threshold ignores board position. | After correctness changes, vary movement, victory and costs separately, use paired seeds and report censored outcomes. Contributions of each cause remain unquantified. |
| P2 · 02, 06–11 | Static review found weak CSV arity/type validation, unchecked parsing, duplicated coordinate logic, stale last-card name after text clears, generic confusion log on role restoration and shield wording broader than alterEnergy protection. | Invalid-input fixtures, structured events and display assertions. Profile repeated navigation and board updates before attributing leaks. |

## Existing checks and desktop evidence

[Clean verify](verification.txt) passed on macOS 27.2.1 arm64, Temurin 25.0.2 with release 17, Maven 3.9.12, JavaFX 21.0.11. JUnit 5.13.4 via Surefire 3.5.4 ran **4 cases**, zero failures/errors/skips. GameTest has two methods × two roles for initialization and frozen pass only. Tests run from target using packaged CSVs. [JaCoCo 0.8.14](raw/jacoco.csv) measured engine 207/460 lines and 60/131 branches, GUI including controller 0/584 lines, total 207/1,044 lines (19.83%). No standalone AI. The Ubuntu workflow requests Temurin 17 and Maven verify on main pushes/PRs. Remote CI and runtime 17 remain unverified. README describes Maven, run.sh requires JAVAFX_HOME, no wrapper.

[Desktop trace](raw/desktop.txt) · [Menu](screens/menu.png) · [Instructions](screens/instructions.png) · [Fresh](screens/computer-fresh.png) · [CPU waiting](screens/waiting.png) · [Midgame](screens/local-mid.png) · [Busy board](screens/computer-late.png) · [Card](screens/card.png) · [CPU result](screens/computer-over.png) · [Local result](screens/local-over.png) · [Rematch](screens/rematch.png).

- Live JavaFX driver to first showing Stage took 456 ms once, excluding JVM process creation. First setup through CSS/layout took 103 ms. Synchronous human roll handlers in CPU play (93) measured median/p95 9.33/10.82 ms. Local (356) measured 6.35/22.17 ms, max 530.50 ms during an alert. Includes modal waits, excludes subsequent frame presentation. No FPS, leak or sustained latency claim. Headless CPU 420,107 turns in 273 ms, roll-only 423,679 in 209 ms including setup and CSV output with game console discarded. Single JVM, order and warmup confound speed comparisons.
- Examined prior docs/game-board.png and all 16 live scene captures. Both local and CPU games finished through real controls, with return to menu and rematch. Selection favored MultiTasker for UI feasibility only. Repeated P and CPU-wait R used accelerator callbacks. Driver dismissed 20 warnings. Physical keyboard, mouse and human usability remain untested.
- Tiny 7–8 px cell labels, hard-to-read gray cost and pale instruction header, unused panel space and ambiguous path stand out. Door styling takes precedence over the finish background. A [forced 1280×720 window](screens/forced-720.png) left 1280×692 content and lost the log. Ordinary board requests 960×840. Every refresh rebuilds 100 cell interiors and installs tooltips. Listener accumulation and leaks remain hypotheses. No separate tutorial, monster picker, pause, settings, statistics, achievements or save recovery to inspect yet. Future visual passes belong to later goals.
