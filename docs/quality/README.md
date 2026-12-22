# Goal 10 · Quality, balance and performance

Everything here was measured on 15 December 2026 on macOS 27.2.1 (arm64, 10 cores), Temurin 25.0.2 compiling for release 17, JavaFX 21.0.11 and Maven 3.9.12 in offline mode. Raw data is in [data](data).

## Summary against the targets

| Target | Result | Status |
| --- | --- | --- |
| ≥85% line coverage, engine and computer players | 97.1% of lines (1,064/1,096), 93.6% of branches. Enforced by `mvn verify`. | Met |
| ≥10,000 representative simulated matches | 46,080 matches on fresh seeds, three modes, all three computer levels, paired seats, both rosters. 0 unfinished, 0 anomalies, 0 invariant violations. | Met |
| 99% of Classic matches within 150 turns | Medium 99.73%, Hard 99.90%, Hard vs Easy 99.90%. Easy 97.29%, Medium vs Easy 97.17%, Hard vs Medium 98.14%. Pooled self-play 98.67%. | Met for Medium and Hard. Missed when Easy plays, and in Hard vs Medium. |
| Classes 40–60% | Classic Medium 42.3–54.2%, Hard 46.9–57.0%. Classic Easy Dasher 66.2%. | Met except with Easy (all modes) |
| Teams near 50% | Classic 47.4–50.3%. Strategy and Quick favor Laughers: Scarer 45.3–48.0%. | Classic met; others slightly low |
| Controlled first-player advantage | Classic 49.5–50.3%, Strategy 48.1–52.8%. Quick 53.6–57.8%. | Classic and Strategy met; Quick missed |
| Hard beats easier levels | Classic Hard vs Medium 56.9% (95% CI 54.7–59.0), Hard vs Easy 79.2% (77.3–80.9). The same holds in Strategy and Quick. | Met |
| 60 FPS where supported | Animated turns: median pulse 16.67 ms, p99 17.66 ms, no pulse over 25 ms. | Met on this Mac |
| No degradation over navigation and rematches | Heap after GC 29.2 → 30.4 MB over 40 cycles. No retired match or screen stayed reachable. | Met |

The Classic target misses with Easy are reported, not hidden. Seeds were never filtered and no match was stopped and scored as a win.

## Rule change: Classic Dasher

Goal 08's Medium self-play put the Classic Dasher at 61.6%. The Goal 04 runs had shown 62–76% across all levels. I swept Dasher tables on training seeds 2,000,000+ ([tuning.txt](data/tuning.txt)). Those seeds were not used again. Over 16,384 Medium matches per variant:

| Dasher moves (die 1–6) | Rush moves | Medium Dasher | Easy Dasher |
| --- | ---: | ---: | ---: |
| 2/3/5/6/8/9 (before) | 4 | 61.9% | 72.3% |
| 2/3/4/5/6/8 | 3 | 51.9% | 67.0% |
| 1/3/4/5/7/8 | 3 | 49.8% | 67.5% |
| **2/3/4/5/6/7** | **3** | **51.2%** | **65.1%** |

I chose the die plus one with a three-move Momentum Rush. It is the easiest table to explain and is as balanced as the alternatives. No table brought Easy under 60%. Easy plays the simplest class best because it brakes at random a quarter of the time and buys powers on impulse. Strategy and Quick keep the Dasher numbers they were tuned with in Goal 08. The guided match stays Quick-based. A test pins all of this (`RulesValidationTest`). On the fresh seeds, the Classic Medium Dasher went from 61.6% to 54.2%.

## Final assessment

Run `sh docs/quality/assess.sh` after `mvn verify`. It takes about 50 minutes on 10 cores.

- **Seeds.** Blocks start at 5,000,000 and none was used for tuning. Easy and Medium self-play use 64 blocks: 5,000,000 to 5,000,063. Head-to-head and Hard runs use the first 16 of those blocks.
- **Matches per block.** Each block plays all 16 class pairings on the standard roster and on the mirrored roster (teams swapped). Every pairing is played twice on the same seed, with the seats swapped. Head-to-head runs also swap which team each level plays.
- **Mode mix.** 15,360 matches each for Classic, Strategy and Quick.
- **Strategy levels.** For each mode: Easy, Medium and Hard self-play, then Medium vs Easy, Hard vs Easy and Hard vs Medium.
- **Turn cap.** A 1,000-turn cap only flags runaway matches for inspection. It was never reached.

All 18 runs together: [assessment.json](data/assessment.json) (machine-readable), [assessment.md](data/assessment.md) (table) and [runs](data/runs) (each run's full `summary.json` and `report.md`, with matchups, monsters, energy, economy, cards and abnormal outcomes).

| Classic | Matches | ≤150 | Mean | Median | P95 | Max | Dasher | Dynamo | MultiTasker | Schemer | Scarer | 1st seat |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Easy self-play | 4,096 | 97.29% | 83.5 | 78 | 135 | 263 | 66.2% | 42.6% | 40.6% | 50.6% | 47.4% | 49.9% |
| Medium self-play | 4,096 | 99.73% | 71.1 | 68 | 109 | 193 | 54.2% | 49.7% | 42.3% | 53.8% | 50.3% | 49.9% |
| Hard self-play | 1,024 | 99.90% | 67.5 | 64 | 101 | 151 | 49.0% | 47.1% | 46.9% | 57.0% | 50.3% | 49.5% |
| Medium vs Easy | 2,048 | 97.17% | 79.1 | 72 | 134 | 325 | 57.9% | 50.1% | 44.5% | 47.4% | 49.2% | 50.3% |
| Hard vs Easy | 2,048 | 99.90% | 68.4 | 65 | 103 | 163 | 55.6% | 49.5% | 45.6% | 49.4% | 48.6% | 50.0% |
| Hard vs Medium | 2,048 | 98.14% | 73.2 | 67 | 124 | 264 | 51.0% | 47.9% | 43.6% | 57.4% | 50.1% | 49.9% |

Lengths count individual turns. Class rates leave out mirror matches.

| Self-play pooled over Easy, Medium and Hard | ≤150 | Dasher | Dynamo | MultiTasker | Schemer | Scarer | 1st seat |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Classic (9,216) | 98.67% | 58.9% | 46.2% | 42.1% | 52.8% | 49.0% | 49.8% |
| Strategy (9,216) | 99.57% | 55.4% | 48.9% | 44.3% | 51.4% | 47.1% | 51.6% |
| Quick (9,216) | 100% | 54.3% | 49.4% | 47.4% | 48.9% | 46.2% | 55.6% |

| First level's win rate (95% CI) | Classic | Strategy | Quick |
| --- | ---: | ---: | ---: |
| Medium vs Easy | 74.8% (72.8–76.6) | 77.8% (75.9–79.5) | 79.6% (77.8–81.3) |
| Hard vs Easy | 79.2% (77.3–80.9) | 84.1% (82.4–85.6) | 80.5% (78.8–82.2) |
| Hard vs Medium | 56.9% (54.7–59.0) | 61.7% (59.5–63.7) | 54.6% (52.4–56.7) |

**Economy and cards (Classic, Medium self-play).**
- *Energy.* The mean energy per racer climbs from 230 at turn 10 to 736 at turn 40 and 1,081 at turn 60. After that it falls slightly, as the racers still playing have lost energy to rivals' doors.
- *Powers.* Per appearance, the Dasher buys 1.1 powers, the MultiTasker 1.9, and the Dynamo and Schemer 2.8 each.
- *Cards.* The movement cards help the drawer most: Position Swap wins 56.9% and Sludge Alert 55.6%. Contamination Code hurts most (33.5%).
- *Comebacks.* The racer behind on energy at turn 40 still wins 32% of matches.

Strategy and Quick have the same breakdown in their run files.

**Stalemates and invalid states.** None. Every match finished below the cap, and the event-ledger audit found 0 violations. Long Classic matches come from Easy. Seed 3 against Easy took 175 turns in the desktop mode check. Easy buys more powers than Medium (MultiTasker 3.6 against 1.9 per appearance) and brakes more often (10–12 times against 7–10). The game is not stuck in these matches: they finish slowly.

**Reproducibility.** A pilot run used only 4 Hard blocks (256 to 512 matches), which gave wide intervals. I raised every Hard run to 16 blocks, made no rule change in between, and report the larger runs. Their blocks include the pilot's. Both are in [tuning.txt](data/tuning.txt), so the pilot can be compared. The full assessment was regenerated from scratch, and [assessment.json](data/assessment.json) came out byte-identical.

## Tests and coverage

`mvn verify` runs 448 JUnit cases, up from 290. 0 fail. JaCoCo runs on every build. The new `core-coverage` check fails the build if `game/engine/**` and `game/ai/**` together fall below 85% of lines. Coverage moved from 95.9% to 97.1% of lines and from 90.2% to 93.6% of branches ([coverage.json](data/coverage.json), [before](data/jacoco-before.csv), [after](data/jacoco.csv)). Surefire now points `doorwayderby.home` at `target/test-home`, so tests can never touch a player's real `~/.doorwayderby`.

New tests:
- `CellLandingTest`: 100 cases, one per cell. Each checks that the path is continuous and that stepping onto the cell gives exactly its effect. Doors pay or charge and are spent, belts and socks transport (socks also cost energy), stations give an ally power or take the rival's surplus, card cells draw, corridors do nothing.
- `InvariantTest`: 30 cases, one per ruleset (5), level (3) and side (2). Seeded legal play is mixed with random, stale-turn and wrong-seat commands. After every command it checks energy, positions, occupancy, stations, the deck, choices, turn handoff and a single winner. It also checks that a rejected command leaves the full engine state unchanged, both random streams included, and that a finished match rejects everything.
- `MatchSummaryTest`: statistics agree with the event ledger of complete matches in each mode. It also covers history-line round trips and damaged lines.
- `RulesValidationTest`: every validation branch of a ruleset. It also pins the mode definitions, so the Classic retune cannot leak into Strategy or Quick, and checks the reset card text for each mode.
- `FxSmokeTest`: builds the real screens in an unshown stage. Home, setup, rules, statistics and achievements are revisited through 20 navigation cycles, and the test checks that they stay in one scene and that old roots detach. It then follows a full match on the real `RaceBoard`: tile placement matches the engine's coordinates, and repeated refreshes add no nodes. Without a display (Linux CI has no X or Wayland) it is skipped. `-Ddoorwayderby.fxSmoke=false` skips it explicitly.

Two existing tests changed because of the documented rule change. `RulesTest` lists the Classic rules that differ from Original; the rush length now equals Original's 3, so it drops off that list. `ModeTest` compares Quick movement with Quick's own Dasher table, which used to equal Classic's. No assertion was weakened.

**Gaps.** `game.gui.view` (18.6%), `game.gui.controller` (4.0%) and `game.gui.factory` (69.9%) are exercised mostly by the native drivers in `docs/*/tools`, which JaCoCo does not instrument. `game.engine.exceptions` sits at 47%: its unused constructors and setter are part of the original course API and were kept. `DecisionTiming` is a measurement tool with no tests.

**CI.** `.github/workflows/build.yml` parses as valid YAML. The `actions/checkout@v7` and `actions/setup-java@v5` tags exist upstream (checked with `git ls-remote`). The workflow runs `mvn --batch-mode verify` on Java 17, which now includes the coverage gate. I simulated the headless runner locally with `-Ddoorwayderby.fxSmoke=false`: 448 tests, 2 skipped, build success. No remote CI run and no Java 17 runtime were available. The local JDKs are 25, 11 and 8.

## Performance

Run `FX=<javafx jars> sh docs/quality/perf.sh`. [PerfCheck](tools/PerfCheck.java) launches the real application with an isolated profile and muted sound, and writes [perf.json](data/perf.json). [perf-under-load.json](data/perf-under-load.json) is the same profile, taken while a simulation used every core.

| Measure | Result |
| --- | --- |
| JVM start to first rendered pulse | 704 ms (1,249 ms under full CPU load). Heap after GC at Home: 19.0 MB. |
| Home → Setup / Setup → match / match → Home | Medians 13.9 / 41.6 / 12.5 ms. P95 22.4 / 57.8 / 15.1 ms. One-time JIT warm-up max 90 / 106 / 29 ms. |
| 40 navigation cycles (with 3 turns played each) | Heap after GC 29.2 → 30.4 MB, with a 30.9 MB peak in between. 17 threads throughout. 94 nodes on the Home scene throughout. The 3 most recent screens and controllers stay reachable throughout; none of the 160 retired objects accumulate. |
| 30 rematches | Median 62 ms. Heap 30.3 → 31.3 MB. No retired match stayed reachable. |
| Engine `submit` | Mean 0.04 ms. |
| Command to settled, normal pace | Median 581 ms, p95 1.9 s. This is deliberate animation time, scaled by the pace setting. |
| Command to settled, express / reduced motion | Median 150 ms / 0.11 ms. |
| Pulse pacing during animated turns | 4,541 pulses at normal pace: median 16.67, p95 17.62, p99 17.66, max 19.96 ms, 60.0 FPS, none over 25 ms. Express: max 17.68 ms. |
| Hard thinking on its worker | JavaFX round trip while the computer acts: median 0.03 ms, max 0.18 ms. Decisions on one thread: Easy and Medium under 0.01 ms; Hard mean 12.9, p95 44.1, max 65 ms ([timing](data/decision-timing.txt)). |
| End of session | 194 retired screens, controllers and matches tracked; 1 still reachable (the last, held for the drivers). 19 threads (the computer and save workers). |

**Baseline comparison.** Goal 07 measured animated pulses at median 16.7 ms and p95 17.3/17.2 ms. A seed-64 match took 69.5 s at 1×, 18.3 s at 4× and 51 ms with reduced motion. After the retune, MotionCheck plays 83 commands over 47 turns: 64.6 s at 1×, 17.2 s at 4×, 52 ms reduced, 57 ms skipped, with median pulse 16.7 ms and p95 17.6/17.5 ms. Goal 04 measured Hard at a mean of 12.5 ms and p95 41.8 ms; this run gives 12.9 and 44.1.

I reviewed board rebuilds (100 persistent tiles; the token layer only changes when occupancy changes), node churn, listeners (scene-bound animations stop and remove their listeners when detached), timelines (one cancellable sequence per command), async cancellation (stale computer answers are discarded) and resource loading (images load once, statically). The profile found no bottleneck that needed a fix, so there is nothing to remeasure. One small defect was fixed: a failed computer decision used to be swallowed silently. It now logs to stderr before the legal fallback move.

**Not measured.** GPU frame times (the profile measures JavaFX pulse intervals), other displays, Windows and Linux, slower hardware and human input.

## Desktop regression after the retune

All on isolated profiles:
- `BoardCheck` passed. Seed 64 now ends on turn 47 instead of 45, so its pinned score totals were updated.
- `MotionCheck` passed its four full traces.
- `ModeCheck matrix` passed all 12 mode and computer configurations.
- `sh docs/progress/check.sh` passed all three launches.
