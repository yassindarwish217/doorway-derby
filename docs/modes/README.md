# Goal 08 · Choose a race

[Compare characters and choose a mode](screens/setup.png) · [Quick Match setup](screens/quick.png) · [Public cards](screens/hand.png) · [Play or trade](screens/decision.png) · [Strategy help](screens/rules.png) · [Results](screens/result.png)

All modes support two local players or one player against Easy, Medium or Hard. Names belong to seats. Monster names identify the same racers throughout the engine ledger, including after a role reversal. Select a class or Random for each team, choose the first player and alternate turns. Rematch keeps those choices, draws a fresh seed and clears the board, deck, cards, powers, statuses, clock and history.

| Mode | Win on cell 99 with | Movement and cards |
| --- | ---: | --- |
| Classic | 1,800 energy | Original balanced move tables, one-cell brake, automatic draws and 30-cell resets |
| Strategy | 1,800 energy | One face-up card each. Unboosted Dasher moves 1/2/3/5/6/7. Other movement and resets follow Classic. |
| Quick Match | 1,100 energy | Add two steps after class movement, before braking. Automatic draws and 12-cell resets. |

A power costs 350. Overshoots stop at 99. A racer who arrives short can recharge 150 per turn. No time limit awards a win.

## Strategy decisions

Press **T** to inspect both slots. Before rolling, spend the single optional action on a power, play the held card free, or trade it for 80 energy without a class bonus. Rolling keeps your card. Frozen players must thaw first. When the slot is occupied, an extra draw resolves immediately. A hand never needs hiding when passing the keyboard.

Holding a swap until the rival pulls ahead can save a long chase. An exposed theft gives the rival a reason to play a shield. A trade can rescue an unfavorable draw or finish a recharge. Choosing to hold risks an immediate second draw. Rerolls and door overrides would add more prompts to the existing movement decision, so this mode concentrates on timing and resource use.

The AI sees public cards on its isolated planning copy. Easy sometimes saves and usually trades unlucky cards. Medium values the trade option, checks shields and rival progress, and can save a swap. Hard compares legal actions on sampled futures with Medium as its fallback. All use the same command validation as the human controls.

## Balanced matchup matrix

Seed blocks beginning at 982000, both rosters including mirrored teams, both opening seats. The three Medium self-play runs each contain 4,096 matches. Class percentages exclude same-class matches. Durations here are individual turns. All 17,664 matches across self-play and head-to-head runs finished before the 1,000-turn inspection cap with zero ledger anomalies.

| Mode | Mean | Median | P95 | Max | Within 150 | Dasher | Dynamo | MultiTasker | Schemer | Scarer | Opener |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [Classic](data/CLASSIC.json) | 71.8 | 68 | 110 | 188 | 99.46% | 61.6% | 46.3% | 42.7% | 49.4% | 49.8% | 49.1% |
| [Strategy](data/STRATEGY.json) | 64.1 | 61 | 93 | 183 | 99.93% | 50.7% | 51.0% | 45.8% | 52.5% | 46.1% | 52.6% |
| [Quick](data/QUICK.json) | 36.5 | 36 | 48 | 78 | 100% | 47.1% | 48.9% | 51.7% | 52.3% | 47.8% | 56.7% |

Classic retains the existing rules despite Dasher exceeding the 60% target. The mixed Medium versus Easy Classic run reached 96.88% within 150 turns. Quick showed an opener edge. A separate 256-block Quick check starting at 1300000 gave 53.0% opener wins in 16,384 matches. These findings warrant further checks. The JSON files contain matchup, energy, card and power data. In Strategy, card swings include trades and overflow resolutions. Unused cards count only as draws in the economy.

| First policy's win rate | Classic | Strategy | Quick | Matches per mode |
| --- | ---: | ---: | ---: | ---: |
| Medium vs Easy | 75.7% | 80.5% | 80.7% | 1,536 |
| Hard vs Easy | 85.2% | 86.7% | 85.2% | 128 |
| Hard vs Medium | 64.1% | 63.3% | 63.3% | 128 |

[Opponent results and intervals](data/opponents.csv). Each Hard comparison covers a single seed block. Repeat across more independent blocks before generalizing the advantage.

## Reproduce

Use Java 17 or newer, Maven and a JavaFX 21 desktop. Set FX to the SDK lib directory or joined base, controls and graphics JAR paths. The driver uses an isolated profile and muted sound. Test pacing sleeps only on the driver worker.

```sh
mvn clean verify
sh docs/modes/compare.sh
mkdir -p target/mode-check
javac --release 17 --module-path "$FX" --add-modules javafx.controls \
  -cp target/classes -d target/mode-check docs/modes/tools/ModeCheck.java
for variant in matrix time screens
do
  java --module-path "$FX" --add-modules javafx.controls \
    -Ddoorwayderby.home=target/mode-check/profile -cp target/classes:target/mode-check \
    game.gui.controller.ModeCheck target/mode-check "$variant"
done
```

The [desktop driver](tools/ModeCheck.java) uses a Medium policy to send legal keyboard and button actions to human seats. Matrix exercises all 12 configurations with accelerated presentation. Screens checks the selection flow, card controls and playback. Time runs two Quick games at normal speed.
