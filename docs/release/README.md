# Build, run and package Doorway Derby

## Requirements

| | Needed | Verified on |
| --- | --- | --- |
| Java | JDK 17 or newer (a full JDK; jpackage is needed only for native packages) | Temurin 17.0.21.1 and Temurin 25.0.2, macOS arm64 |
| Maven | Nothing to install: `./mvnw` downloads Maven 3.9.12 and checks its SHA-256 | Maven Wrapper 3.3.4 |
| JavaFX | Nothing to install: Maven downloads JavaFX 21.0.11 for the current OS | macOS arm64 (`mac-aarch64` JARs) |
| Display | Any desktop. Minimum window 1080×640. | One built-in display, 1470×923 logical points at 2× |

## Commands

```bash
./mvnw javafx:run                         # run the game (Windows: mvnw.cmd javafx:run)
./mvnw verify                             # compile, 518 tests, JaCoCo report, 85% engine+AI line gate
./mvnw verify -Ddoorwayderby.fxSmoke=false    # same, skipping the JavaFX window tests (headless CI)
bash run.sh                               # same as ./mvnw javafx:run
bash packaging/package.sh                 # native app image in target/dist
bash packaging/package.sh dmg             # macOS disk image in target/dist
```

- Game content (`cells.csv`, `cards.csv`, `monsters.csv`) and art (`assets/factory`) are packaged into the JAR as classpath resources. A CSV in the working directory overrides the packaged one.
- Player data lives in `~/.doorwayderby` (`playback.properties`, `profile.stats`, `match.save` and their backups). Use `-Ddoorwayderby.home=<folder>` for another location; every test and check driver does, so they never touch a real profile. A profile from before the rename (`~/.doordash`) is copied to the new folder on first start and the old folder is kept as a backup.
- The simulator needs no window: `java -cp target/classes game.sim.BalanceSimulator ...`. Its options are documented at the top of [BalanceSimulator.java](../../src/game/sim/BalanceSimulator.java), with examples in [BALANCE.md](../BALANCE.md).

## Native packages

`packaging/package.sh` runs `./mvnw clean verify`, copies the JavaFX JARs Maven resolved for this OS, and calls jpackage. jpackage links a trimmed Java runtime containing `java.base`, `java.desktop` (Java Sound) and the JavaFX modules, adds the game JAR, and sets the icon:

| OS | Icon | Default output | Other types |
| --- | --- | --- | --- |
| macOS | `packaging/icons/doorway-derby.icns` | `target/dist/Doorway Derby.app` | `dmg`, `pkg` |
| Linux | `packaging/icons/doorway-derby-1024.png` | `target/dist/Doorway Derby/` | `deb` (needs `dpkg-deb`), `rpm` (needs `rpmbuild`) |
| Windows | `packaging/icons/doorway-derby.ico` | `target\dist\Doorway Derby\` | `exe`, `msi` (need the WiX Toolset) |

jpackage only builds for the operating system and CPU it runs on, so each package must be built on its own platform.

**Windows** (PowerShell, JDK 17+ on `PATH`). The script is bash, so either run it from Git Bash, or run the same steps by hand:

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DincludeScope=runtime -DincludeGroupIds=org.openjfx -DoutputDirectory=target\jpackage\all
mkdir target\jpackage\input, target\jpackage\modules
copy target\doorway-derby-1.1.0.jar target\jpackage\input\
copy target\jpackage\all\javafx-*-win.jar target\jpackage\modules\
jpackage --type app-image --name "Doorway Derby" --app-version 1.1.0 --vendor "Yassin Darwish" `
  --icon packaging\icons\doorway-derby.ico --input target\jpackage\input --main-jar doorway-derby-1.1.0.jar `
  --main-class game.gui.Main --module-path target\jpackage\modules --add-modules javafx.controls,java.desktop `
  --java-options "--enable-native-access=javafx.graphics" --dest target\dist
```

**Linux** (JDK 17+, `bash packaging/package.sh` or `bash packaging/package.sh deb`).

The regenerable icon sources: `java packaging/tools/MakeIcons.java assets/factory/crew.png packaging/icons assets/factory/icon.png`, then on macOS `iconutil -c icns packaging/icons/doorway-derby.iconset -o packaging/icons/doorway-derby.icns`.

## What was verified for version 1.0.0 (15 December 2026)

| Check | Result |
| --- | --- |
| Clean copy of the working tree, empty Maven repository, `./mvnw clean verify` on JDK 25 | Wrapper downloaded and verified Maven 3.9.12; all dependencies resolved from Maven Central; 448 tests, 0 failures, 0 skipped; coverage gate met. |
| Same clean copy on Temurin 17.0.21.1 | 448 tests, 0 failures, 0 skipped (the JavaFX smoke tests ran on the display). |
| `./mvnw javafx:run` from the clean copy, JDK 25 and JDK 17 | The game window "Doorway Derby · The night shift" opened at 1366×868 with no JavaFX setup (checked through the macOS window list). |
| `bash packaging/package.sh` and `dmg` | `Doorway Derby.app` (100 MB) and `Doorway Derby-1.0.0.dmg` (41 MB). The runtime image holds `java.base java.datatransfer java.xml java.prefs java.desktop javafx.base jdk.unsupported javafx.graphics javafx.controls`. |
| Launch the app image, and the app inside the mounted DMG | Both opened the game window; bundle identifier `io.github.yassindarwish217.doorwayderby`, version 1.0.0, original icon. |
| CI workflow | YAML parses; `actions/checkout@v7`, `actions/setup-java@v6` and `actions/upload-artifact@v7` are current releases; the simulation step's command ran locally (256 matches, 0 anomalies). Not yet run on GitHub. |
| Windows, Linux, Intel Mac | **Not tested.** Instructions above are based on jpackage's documented options. |

Notes:
- With JDK 25, jpackage prints "No JDK Modules found": JDK 25 ships without `jmods` and jpackage links from the running JDK's image instead (JEP 493). The resulting runtime was inspected and runs.
- JavaFX 21 on JDK 24+ prints `sun.misc.Unsafe` deprecation warnings from its Marlin renderer. They are harmless and come from JavaFX itself.
- The macOS app is unsigned; on another Mac, Control-click the app and choose Open the first time.

## Gameplay GIF

The README GIF was recorded from the real application by [DemoCapture](tools/DemoCapture.java): a Classic match (seed 64, the Scarer Dasher against the Medium computer's Laugher MultiTasker) at normal speed, 100 frames 150 ms apart, scaled from 1280×720 to 720×405. Only the changed rectangle of each frame is stored.

```bash
./mvnw verify
FX=<javafx-base>:<javafx-graphics>:<javafx-controls JARs for your OS>
javac --release 17 --module-path "$FX" --add-modules javafx.controls -cp target/classes -d target/demo docs/release/tools/DemoCapture.java
java --module-path "$FX" --add-modules javafx.controls -Ddoorwayderby.home=target/demo/home \
  -cp target/classes:target/demo game.gui.controller.DemoCapture docs/media/gameplay.gif 100 720 150
```
