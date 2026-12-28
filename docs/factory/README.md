# Doorway Derby · The night shift

Launch with `mvn javafx:run`. Choose Scarers or Laughers. Pick a face for player one to read the class guide, or leave **Random monster** selected. A team change resets the pick. Play Again keeps an explicit pick and rerolls a random one. The opposite seat is drawn from the other team, including for local play.

[Scarers](screens/scarer.png) · [Laughers](screens/laugher.png) · [Laptop match](screens/laptop.png) · [Movement choice](screens/choice.png) · [Winner](screens/winner.png)

## Art inventory and credits

The three PNGs in [assets/factory](../../assets/factory/) are original outputs of OpenAI's built-in Imagegen tool, generated for this project on 15 December 2026. Codex created the art direction and prompts, names, CSS, JavaFX shapes and component code for this project. No external source images, stock packs or font files were imported. The generated files are used under the account's OpenAI output terms. No separate public asset license has been assigned. JavaFX uses the host's installed System font under its platform license. The lettering is part of the logo image.

| File | Source and use |
| --- | --- |
| foundry.png | 1672 × 941 hall painting. The left portal, suspended doors, platforms, hazard sign and right canisters frame the central controls. Factory.scene layers a center-cover painting, vignette or match scrim, static foreground sparks on menus, then live content. |
| wordmark.png | Transparent 3175 × 630 lettering with a lit door in the second o, drawn by [MakeWordmark.java](../../packaging/tools/MakeWordmark.java). Use Factory.logo(width). |
| crew.png | Transparent 1774 × 887 atlas. Factory.portrait(monster, size) selects a viewport on the cached portrait or token sheet. Preserve row and column order below. |
| factory.css | Shared controls, type, focus and tile states. Included by Factory.scene. |
| [Symbol.java](../../src/game/gui/factory/Symbol.java) | Native paths, circles and rounded dice. Includes both team doors, spent and finish doors, flag, card, belt, spill, shield, frost, confusion, rush, focus, theft, energy and six die faces. |
| [BoardTile.java](../../src/game/gui/factory/BoardTile.java) | Persistent tile, number, illustration, hover details, move and brake destinations, spent state, station and occupant chips. |

## Cast and integration

| Atlas row | Dasher | Dynamo | MultiTasker | Schemer |
| --- | --- | --- | --- | --- |
| Scarer | Flintzip · flame crest | Cragvolt · crystal horns | Mothimble · three eyes | Vesperix · bat ears |
| Laugher | Skimfin · frilled fins | Popcoil · spines | Tinkettle · hard hat | Rusebud · single horn |

Keep exactly one [CSV definition](../../monsters.csv) per original role and class for this atlas. The CSV owns the names, jobs and initial energy. The picker passes a class into Game.Setup. The engine still owns the seeded draw, rules, prices and outcomes. ClassGuide reads the rules. Portraits retain the original role during confusion. The live status panel names the temporary role and duration. Earlier match reports correspond to their own CSV versions.

The [JavaFX kit](../../src/game/gui/factory/) uses System regular and bold, with 12 px board labels, 14 px body, 16 px names and actions and 25 px player names. Use 4 px spacing increments, 8–12 px between related controls and 20 px panel insets. Midnight surfaces carry pale text. Cyan marks energy, amber marks primary actions, violet fangs and orange smiles identify teams. An X marks a spent door. Player faces have light rims and stationary monsters sit on teal. Choice buttons repeat the corresponding destination number.

Use Factory.button, selector, hint and status for shared states. Hover lights the edge, pressing moves the button down, keyboard focus draws a pale ring, and disabled actions use muted fills. Use Tab, arrow keys and Space for selectors, Enter to start and R/P/M/B for actions. CrewPicker and PortraitPanel share ClassGuide. Refresh the panel and existing tiles after accepted commands. EnergyMeter caps the fill at the goal while retaining the actual amount in text.

## Verification

[1× sheet](screens/details.png) · [2× sheet](screens/details-2x.png). The two sheets reverse the background brightness. Each face appears at 88 logical pixels and at 21, 26, 28 and 36 pixels. In the game the compact and regular boards use 42 and 52 pixel tiles. The shared tokens are 21 and 26 pixels, solo tokens 26 and 36. Player panels use 88 and 112. Small faces rely on the outer silhouette, headgear and matching larger portrait.

Run from the repository root in a desktop session. Set FX to the JavaFX SDK lib directory or the platform-specific JavaFX base, graphics and controls JARs separated by the platform path separator. The two drivers use separate output directories. To play the game itself, use `./run.sh`, which needs only a JDK.

```sh
mvn clean verify
mkdir -p target/factory-check target/factory-check/hard
javac --release 17 --module-path "$FX" --add-modules javafx.controls \
  -cp target/classes -d target/factory-check docs/factory/tools/FactoryCheck.java docs/ai/tools/Smoke.java
java --module-path "$FX" --add-modules javafx.controls \
  -Ddoorwayderby.home=target/factory-check/profile -cp target/classes:target/factory-check game.gui.controller.FactoryCheck target/factory-check/local
java --module-path "$FX" --add-modules javafx.controls \
  -Ddoorwayderby.home=target/factory-check/profile -cp target/classes:target/factory-check game.gui.controller.Smoke target/factory-check/hard
```

FactoryCheck launches Main, inspects the menu and help, activates every portrait, checks that the last pick reaches the match, checks scene fit with a 60 px desktop allowance, drives both local seats through the buttons and exercises rematch and captures size sheets. The Hard smoke driver uses keyboard accelerators and checks input locking, stale answers, victory and rematch.

## Wordmark

Not a generated image. `java packaging/tools/MakeWordmark.java assets/factory/wordmark.png` draws it with Java2D: “Doorway” in icy cyan and “Derby” in golden yellow, Arial Rounded MT Bold slanted 13%, a midnight navy contour, a deep violet extrusion, gloss, metal rivets, speed streaks and a lit arched factory door in the second o.
