# Balance update: Easy's Dasher and the Quick Match opener

Version 1.0.0 left two misses open: Easy's Dasher won too often, and the first player in Quick Match had an edge. Both are fixed with small changes. Classic and Strategy numbers are the same as before.

## What changed

| Change | Before | Now |
| --- | --- | --- |
| Easy, move or brake with a Dasher | picks at random 1 time in 4 | 3 times in 4 (other classes stay at 1 in 4) |
| Easy, buying a power without a surplus | 10% of turns | never |
| Quick Match, second player | no bonus | starts with 125 extra energy (`secondSeatEnergy`) |
| Medium, and Hard through it | far ahead, it could pay for a power and lose the chance to win on that roll | winning now is never worth less than leading |

**Why Easy's Dasher won so much.** Easy wastes energy on impulse powers. That hurts the classes that live from energy, while a Dasher mostly runs and recharges at the finish. Without the impulse the other classes recover, and the extra slips take away the rest of the Dasher's edge.

**Why 125.** Moving first is worth about half a turn, which matters in a short race. On training seeds the first seat won:

| Bonus | 0 | 50 | 75 | 100 | 125 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Easy against Easy | 51.8% | 51.0% | 50.6% | 50.2% | 49.6% |
| Medium against Medium | 54.3% | 52.8% | 52.0% | 51.0% | 50.2% |

A lower or higher energy target, recharge, power price or step bonus left the first seat at 52% or more with Medium.

## Before and after

Same fresh seeds for both versions (34,000,000 and up, never used for tuning), both rosters, every pairing from both seats. 65,536 matches per Classic and Strategy cell, 98,304 per Quick Match cell. All matches finished, no anomalies.

| Same level on both seats | | Dasher | Dynamo | MultiTasker | Schemer | First seat | Within 150 turns |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Easy, Classic | before | 64.9% | 44.5% | 41.5% | 49.1% | 49.8% | 97.40% |
| | **now** | **56.4%** | 50.5% | 45.9% | 47.1% | 51.1% | 98.78% |
| Easy, Strategy | before | 60.9% | 44.4% | 43.5% | 51.2% | 50.1% | 98.93% |
| | **now** | **52.9%** | 52.0% | 46.7% | 48.5% | 50.0% | 99.53% |
| Easy, Quick Match | before | 61.6% | 46.9% | 44.2% | 47.3% | 51.4% | 100% |
| | **now** | **52.8%** | 54.3% | 46.1% | 46.8% | **49.2%** | 100% |
| Medium, Classic | before | 52.4% | 49.6% | 46.1% | 51.9% | 50.6% | 99.55% |
| | now | 52.5% | 49.9% | 46.2% | 51.4% | 50.7% | 99.98% |
| Medium, Strategy | before | 51.1% | 51.6% | 44.2% | 53.1% | 51.4% | 99.96% |
| | now | 51.1% | 51.8% | 44.3% | 52.8% | 51.5% | 100% |
| Medium, Quick Match | before | 49.1% | 49.4% | 50.7% | 50.8% | 53.9% | 100% |
| | **now** | 51.2% | 48.0% | 49.2% | 51.6% | **49.7%** | 100% |

The levels stay as far apart as they were:

| First level wins | | Classic | Strategy | Quick Match |
| --- | --- | ---: | ---: | ---: |
| Medium against Easy (49,152 matches each) | before | 76.8% | 78.1% | 79.7% |
| | now | 76.9% | 78.7% | 78.9% |
| Hard against Easy | 1.0.0 assessment | 79.2% | 84.1% | 80.5% |
| | now | 78.8% | 83.6% | 80.3% |
| Hard against Medium | 1.0.0 assessment | 56.9% | 61.7% | 54.6% |
| | now | 55.0% | 59.1% | 53.5% |

Hard is slow to simulate, so its samples are smaller: 1,024 matches per cell now (seeds 35,000,000 and up, 95% intervals about ±3 points) against 2,048 on other seeds in the [1.0.0 assessment](../quality/README.md). The small drop against Medium is inside that margin. Every interval still lies above 50%, the closest being Hard against Medium in Quick Match (50.5–56.6%).

Hard against Hard in Quick Match, 1,536 matches on the same seeds: the first seat won 52.9% before and 49.2% now (±2.5 points).

## Reproduce

```bash
java -cp target/classes game.sim.BalanceSimulator --rules QUICK --roster both --strategy MEDIUM --blocks 1536 --seed 34000000 --turn-cap 1000 --out target/sim
```

The "before" rows are the same command on version 1.0.0. `SimulatorTest.easyBalanceGate` and `SimulatorTest.quickSeatGate` keep both results in the build on another set of seeds.

Matches saved by 1.0.0 continue without the bonus.
