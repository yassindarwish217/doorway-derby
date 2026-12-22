# How the computer opponents decide

Doorway Derby has three computer levels in `game.ai`. They have no JavaFX code, and the desktop game and the simulator use the same classes. This page explains the algorithms; the measurements and tuning history are in [ai/README.md](ai/README.md) (Goal 04), [modes/README.md](modes/README.md) (Goal 08) and [quality/README.md](quality/README.md) (Goal 10, version 1.0.0) and [balance/easy-and-quick.md](balance/easy-and-quick.md) (the later update).

## The decisions

A turn offers at most three decisions:

1. **Before rolling:** use the class power (350 energy), or in Strategy mode play or trade the held card, or just roll.
2. **After rolling:** when stopping one cell short lands on a different tile, move the full distance or brake.
3. Everything else (tile effects, card draws in Classic) is automatic.

So a computer player is a function from what it can see to one of `POWER`, `PLAY_CARD`, `TRADE_CARD`, `ROLL`, `MOVE` or `BRAKE`, submitted as an ordinary command.

## Fairness: no peeking, no bonuses

```mermaid
flowchart LR
    live["Live Game<br/>(real dice and deck order)"] -->|"planningCopy(seed)"| copy["Planning copy<br/>same visible state,<br/>hidden parts redrawn"]
    copy --> think["Easy / Medium / Hard<br/>think only here"]
    think -->|"Action"| cmd["Game.command(action)<br/>actor + turn"]
    cmd -->|"submit"| live
```

- `Game.planningCopy(seed)` keeps everything a person can see: positions, energy, statuses, spent doors, held cards, the pending choice, the turn and which cards are still undrawn (a person can count the public draws). It replaces the two hidden things, future dice and the order of the undrawn cards, with draws from the computer's own seeded stream.
- A test plays every level on 60+ positions from real matches against a twin game with the same visible state but different hidden dice, deck order and seed. The decision is identical every time. Another test checks that thinking consumes no live random numbers.
- The answer goes through `Game.submit` like a key press. The simulator's ledger audit treats an illegal computer action as an anomaly; across all audited runs there were none.

## Easy: readable rules with mistakes

- Move or brake: pick the stop where energy changes most in its favor right now (own fresh door good, rival door bad, ties take the full move).
- One choice in four is random; with a Dasher, three in four. The simple rule suited the Dasher so well that it won 61–65% of its matches.
- Buy the power only with a clear surplus (enough left to win after paying).
- It never looks at the rival or ahead, so it walks into threats.

## Medium: a one-turn race model

`MediumPlayer` with `Evaluation` scores a position as an **advantage measured in turns**:

- *My turns to win* = turns to reach 99 at my class's average speed (counting speed charges) + recharge turns for the energy I will still be missing on arrival.
- *Energy on arrival* = current energy + every unused own-team door ahead × the chance of stopping on it (about 1.6 ÷ average move, because braking gives two possible stops) − expected warning-sign penalties.
- *Advantage* = rival's turns to win − mine − 8 × the exact chance the rival wins on its very next turn (counting the die faces that reach 99 with enough energy).

For each legal option Medium resolves the resulting tile in the model (doors, socks, stations, card cells valued at the rarity-weighted average card), adds door denial, and takes the larger advantage. It buys a power only when the projected advantage after paying beats rolling by 0.25 turns. An immediate win is always taken. Medium is deterministic and runs in microseconds.

## Hard: sampled lookahead on the real engine

`HardPlayer` is a determinized Monte Carlo search:

1. Start from Medium's choice.
2. For each legal option, play up to **400 sampled futures** on planning copies of the real engine, to the end of the match or 120 turns. Inside a future both racers play Medium, so freezes, theft, cards and door denial act through the real rules.
3. Both options share every future (common random numbers), so the comparison measures the decision, not the dice.
4. A finished future scores 1 or 0; an unfinished one scores a logistic of Medium's advantage.
5. Switch away from Medium's choice only if the paired mean difference is positive **and at least two standard errors**.
6. Stop at the 1.5 s desktop limit or on cancellation; with fewer than 8 finished futures, keep Medium's choice.

Step 5 matters. The first version switched whenever the other option looked better and **lost to Medium (42.8%)**: most options are near ties, and choosing the better-looking one in a small sample mostly chooses noise (the winner's curse). With the gate and a budget sweep (48, 160, 400, 800 futures), 400 was the point where more samples stopped helping.

## Results

Final assessment on fresh seeds, paired seats, both team rosters ([quality](quality/README.md)):

| First level's win rate (95% CI) | Classic | Strategy | Quick |
| --- | --- | --- | --- |
| Medium vs Easy | 74.8% (72.8–76.6) | 77.8% (75.9–79.5) | 79.6% (77.8–81.3) |
| Hard vs Easy | 79.2% (77.3–80.9) | 84.1% (82.4–85.6) | 80.5% (78.8–82.2) |
| Hard vs Medium | 56.9% (54.7–59.0) | 61.7% (59.5–63.7) | 54.6% (52.4–56.7) |

Decision time on one thread (Apple silicon): Easy and Medium take microseconds; Hard averages 12.5 ms (p95 41.8, p99 53.0, max 81 ms over 6,117 decisions), far below the 1.5 s limit ([timing](ai/timing.txt)).

## In the desktop game

- The controller takes the planning copy on the JavaFX thread, computes the decision on a daemon thread and applies it on the JavaFX thread, only if the same match, turn and screen are still current. Restart, rematch, pause and Home cancel it.
- A computer step waits about one second at normal pace (650 ms × 1.6, divided by the pace rate) so a person can follow it.
- If a search ever fails, it logs the error and plays a legal fallback (MOVE while a choice is pending, otherwise ROLL).
- While Hard thinks, a JavaFX-thread probe measured at most 0.18 ms round trip ([perf](quality/data/perf.json)).

## Limits

- Hard is about 5 to 12 points better than Medium, not crushing: Doorway Derby has few decisions per turn and a lot of dice luck. A stronger playout policy or a learned evaluation could widen the gap at a higher cost.
- Easy's Dasher still wins a little more than its share (53–56%, [measured](balance/easy-and-quick.md)).
- All difficulty measurements are computer against computer. No human players were measured.
