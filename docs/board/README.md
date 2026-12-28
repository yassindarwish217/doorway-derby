# Goal 06 · Classic board

Run `mvn javafx:run`. Choose **Play Classic**, then select local or computer play. Choose either seat to open. Swap teams preserves the class picks. Random draws from the assigned team each time a match starts. Play again preserves all setup choices. The AI can occupy either engine seat.

[Home](screens/home.png) · [Setup](screens/setup.png) · [Both racers at start](screens/crowded.png) · [Fresh game](screens/fresh.png) · [Pause](screens/pause.png) · [Results](screens/results.png)

## Play and inspection

| Control | Effect |
| --- | --- |
| R | Roll, skip a frozen turn or recharge at the finish |
| P | Buy the current class power when the engine allows it |
| M / B | Move or brake. Destination numbers include transports. The line below the buttons shows intermediate stops. |
| Click a tile | Inspect the tile, effect and occupants |
| Tab to the board, arrows, Enter or Space | Explore visually adjacent tiles and inspect the focused cell |
| C / H | Read the card reference or expand the event history |
| Esc | Pause, dismiss an overlay or go back from help |
| F11 | Toggle fullscreen across screens |

The engine resolves card effects when drawn. The card reference uses the public deck distribution. The latest draw stays visible until the next draw. All match overlays suspend the clock and computer. A decision that finishes while paused waits for resume. Exit to Home, change setup and restart retire the previous controller. The result score shows final position and energy, the two Classic win conditions. Cards count draws, powers include free encounters and purchases, doors count actual activations. Duration is active match time. Automated screenshots include time spent taking snapshots.

## Visual pass 1

[Goal 05 board](../factory/screens/choice.png) · [First Goal 06 capture](screens/choice-before.png) · [Revised same turn](screens/choice.png)

In the first capture, braking from the proposed landing at 75 led to 64 without explaining why. The revised line shows the stop on 74 and the slide to 64. The endpoint now shows its energy or used state. Common panel heights keep the buttons from jumping as the die, status and history change. The compact layout leaves space for several effects and keeps the ability explanation available on hover. History opens on the most recent turn.

| JavaFX scene | Evidence |
| --- | --- |
| 1080 × 612 | [Freeze, confusion and speed together](screens/stacked.png) |
| 1280 × 720 | [Movement choice](screens/choice.png), [cell details](screens/inspect.png), [history](screens/history.png) |
| 1366 × 768 | [Card draw and transfer](screens/card.png) |
| 1440 × 900 | [Power and remaining duration](screens/power.png) |
| 1920 × 1080 | [Large board](screens/large.png) |

The driver renders the actual scene root at each logical size. It also changes the native window size, enters and exits fullscreen and captures an additional 2× rendering.

## Reproduce

Use a desktop session. Set FX to the JavaFX 21 SDK lib directory or the platform's base, graphics and controls JAR paths separated by the path separator. Commands below use a Unix classpath.

```sh
mvn clean verify
mkdir -p target/board-check
javac --release 17 --module-path "$FX" --add-modules javafx.controls \
  -cp target/classes -d target/board-check docs/board/tools/BoardCheck.java
java --module-path "$FX" --add-modules javafx.controls \
  -Ddoorwayderby.home=target/board-check/profile -cp target/classes:target/board-check game.gui.controller.BoardCheck target/board-check/screens
```

[BoardCheck](tools/BoardCheck.java) drives Main, actual controls and key events. The reference CPU chooses the human commands in the two complete games. It checks turn ownership, rejected shortcuts, pause while Hard prepares, setup retention, score totals, returning home during CPU play and rematch. Earlier factory and AI desktop drivers target the revisions that introduced them. This driver supersedes their menu and scene assumptions.
