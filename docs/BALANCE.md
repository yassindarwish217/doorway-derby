# Balance: method and before-and-after results

This page summarizes how Doorway Derby was balanced and what changed. The full evidence is in four places, each with its raw `summary.json` files and commands:

- [baseline](baseline/README.md): the original game, measured before any change (Goal 01).
- [balance](balance/README.md): the simulator, root causes and the Classic ruleset (Goal 03).
- [modes](modes/README.md): Strategy and Quick Match tuning (Goal 08).
- [easy-and-quick](balance/easy-and-quick.md): the update after 1.0.0 that fixed two misses listed below.
- [quality](quality/README.md): the Dasher retune and the final 46,080-match assessment (Goal 10).

## Method

**One engine, no shortcuts.** The simulator in `game.sim` plays matches only through `Game.submit`, the same entry point as the desktop game. After every command `MatchRunner` rebuilds every balance and position from the emitted events and compares this ledger with the live state; it also checks transfer conservation, exact payments, single winners, turn handoff and that moves follow the announced route. Any disagreement or rejected command marks the match as an anomaly: no winner, excluded from every metric, listed separately, and the command exits with status 2.

**Designs that separate class, team and seat.**
- *Matrix*: every class pairing the roster allows, each played from both seats on the same seed (a seat-swap pair).
- *Both rosters*: the standard `monsters.csv` and a mirrored copy with teams swapped, so every class is measured on both teams.
- *Sampled*: monsters picked exactly as the desktop game picks them.
- Head-to-head runs also swap which team and seat each computer level plays.

**Honest counting.**
- A turn cap (1,000) only flags runaway matches. A capped match has no winner and is never counted as a win; "of all" rates keep it in the denominator.
- Class rates exclude mirror matches. Rates come with Wilson 95% intervals where they compare levels.
- Seeds are a base plus a block number and are written into every summary. The match list depends only on the configuration, never on results.

**Training and validation seeds kept apart.** Seeds 1–300 (Goal 03), 2,000,000+ (Goal 10 sweeps) and the Goal 08 blocks were used to choose rules. Validation used seeds never used for tuning: 1,000,001+ (Goals 03–04) and 5,000,000+ (the final assessment). A third range gates the build (`SimulatorTest.classicBalanceGate`).

**Reproducible.** Every run is deterministic: reruns produced byte-identical `summary.json` files, and a single-threaded run matched the parallel run. The final assessment was regenerated from scratch with an identical aggregate.

**Iterate on causes, not symptoms.** Each change was tested as a controlled experiment with ablations (remove one change, keep the rest) and sweeps, as recorded in [balance/README.md](balance/README.md) and [quality/data/tuning.txt](quality/data/tuning.txt).

## What was wrong (Goal 01 and 03 findings)

1. **No endgame.** A racer who reached 99 without enough energy had to lap the board past doors it had already used, so energy plateaued and about two thirds of matches never finished.
2. **Broken energy accounting.** A 500 payment cost a Dynamo 1,000; a steal gave the victim energy. Fixed in Goal 02 before any tuning.
3. **Movement parity.** The Dasher's ×2 movement only landed on even distances, so it stepped over the odd-numbered doors it needed.
4. **Runaway economies.** Dynamo ×2 and MultiTasker +200 per door dominated; the Schemer's 10-energy theft did nothing.
5. **Powers were a trap.** At 500 against a 1,000 target, buying one almost always lost.

## Changes, with the evidence that chose them

| Change | Goal | Why |
| --- | --- | --- |
| Finish recharge (150 per turn on cell 99), shared finish | 03 | Creates a real endgame. Without it only 85.4% finish within 150 turns. 100 left 93.7%; 200 and 300 pushed the Dasher to 66% and 78%. |
| Move-or-brake choice | 03 | The shared tactical decision. Without it the Dasher wins 73.2%. |
| Target 1,800, power 350, reset cards back 30 cells | 03 | The finish must be earned; a power becomes a choice; resets no longer restart the race. |
| Class numbers (Dynamo ×1.5, MultiTasker 1–5 and +175, Schemer +30 and 125 theft) | 03 | With the original class numbers inside Classic the MultiTasker wins 7.6% and the Dasher 80.1%. |
| Classic Dasher: die + 1 (2–7), three-move rush | 10 | Medium self-play had the Dasher at 61.9%. The chosen table gave 51.2% over 16,384 training matches and was the simplest to explain. |
| Strategy Dasher 1/2/3/5/6/7; Quick target 1,100, +2 steps, 12-cell resets | 08 | Strategy Dasher 63.9% → 50.7%. Quick targets 900 and 1,350 gave wider class ranges than 1,100. |

## Before and after

Same engine, comparable designs. "Before" is the original game (Goal 01, 1,000 matches per policy, unseeded) or the Goal 02 engine with the original numbers (Goal 03, seeded). "After" is the final assessment on fresh seeds.

| Measure | Original game (Goal 01) | Original rules on the fixed engine (Goal 03) | Final Classic, Medium self-play (Goal 10) |
| --- | --- | --- | --- |
| Matches | 1,000 | 10,800 | 4,096 |
| Finished within 150 turns | 10.5% | 22.61% | **99.73%** |
| Unfinished at the cap | 70.7% at 500 | 65.7% at 1,000 | **0** at 1,000 |
| Median / p95 / max turns | >500 / — / — | >1,000 / 296 / 681 (finished) | **68 / 109 / 193** |
| Dasher / Dynamo / MultiTasker / Schemer | 7 / 14 / 268 / 4 of 293 wins | 15.0 / 82.7 / 45.9 / 8.5% | **54.2 / 49.7 / 42.3 / 53.8%** |
| Scarer team | 48.5% of wins | 50.1% | **50.3%** |
| First seat | 47.4% of wins | 50.9% | **49.9%** |
| Anomalies | not audited | 0 | **0** |

Final assessment across every mode and level (46,080 matches, [assessment.md](quality/data/assessment.md)):

| Self-play pooled over Easy, Medium and Hard | Within 150 | Dasher | Dynamo | MultiTasker | Schemer | Scarer | First seat |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Classic (9,216) | 98.67% | 58.9% | 46.2% | 42.1% | 52.8% | 49.0% | 49.8% |
| Strategy (9,216) | 99.57% | 55.4% | 48.9% | 44.3% | 51.4% | 47.1% | 51.6% |
| Quick (9,216) | 100% | 54.3% | 49.4% | 47.4% | 48.9% | 46.2% | 55.6% |

## Targets: met and missed

| Target (master brief §19) | Result |
| --- | --- |
| ≥10,000 representative matches | Met: 46,080 on fresh seeds, 0 unfinished, 0 anomalies. |
| 99% of Classic matches within 150 turns | Met for Medium (99.73%) and Hard (99.90%) self-play and Hard vs Easy. **Missed** when Easy plays (97.29%, Medium vs Easy 97.17%) and Hard vs Medium (98.14%). |
| Classes within 40–60% | Met for Classic Medium (42.3–54.2%) and Hard (46.9–57.0%). **Missed** by Easy's Dasher (61–66% in every mode). |
| Teams near 50% | Classic 47.4–50.3%. Strategy and Quick slightly favor Laughers (Scarer 45.3–48.0%). |
| First-player advantage controlled | Classic 49.5–50.3%, Strategy 48.1–52.8%. **Quick 53.6–57.8%**. |
| Every class viable | Every class wins 42–58% in Medium and Hard self-play in every mode. |
| Hard beats easier levels | Met in every mode: every head-to-head interval lies above 50%. |

**Later update.** Easy's Dasher and the Quick first seat are fixed, see [easy-and-quick](balance/easy-and-quick.md). The tables above describe version 1.0.0.

Why the misses were left in 1.0.0: Easy plays the simplest class best because it brakes at random and buys on impulse; no Dasher table tried brought Easy under 60% without unbalancing Medium and Hard ([tuning](quality/data/tuning.txt)). Quick's first-seat edge comes from its short race; a fix (for example a small energy handicap for the opener) would change how the mode plays and was left as a documented option. None of these were hidden by filtering seeds or stopping matches.

## Reproduce

```bash
./mvnw verify
sh docs/balance/tools/run-experiments.sh   # Goal 03 runs
sh docs/ai/tools/run-experiments.sh        # Goal 04 head-to-heads (about 50 min on 10 cores)
sh docs/modes/compare.sh                   # Goal 08 modes
sh docs/quality/assess.sh                  # final assessment (about 50 min on 10 cores)
```
