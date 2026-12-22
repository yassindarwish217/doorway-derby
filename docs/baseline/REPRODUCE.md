# Reproduce Goal 01

Run from a Git checkout with the original revision available, Bash, JDK 17+ (measured on 25.0.2), Maven 3.9+, Python 3, tar and shasum.

```bash
B="$PWD/docs/baseline"
bash "$B/tools/check.sh"
```

The script restores the local snapshot if available, otherwise it extracts the original tracked files from revision aafa5b0. It verifies SHA-256 hashes, runs the build and coverage, checks regression probes and generates two new cohorts with replay. The private snapshot, original raw matches and machine-specific logs stay local. Exact historical replay runs only when raw/matches.csv is present. It prints a scratch path and leaves evidence there. Use `CACHE=/absolute/path/to/populated/repository bash "$B/tools/check.sh"` for offline Maven. Otherwise the standard Maven repository resolves dependencies. The initial audit used a copy of a local Maven cache with `-o -Dmaven.repo.local=<cache>` for clean verify, then `-U` in place of `-o` for the missing coverage plugin. The [second run](raw/recheck/summary.txt) used the populated cache offline.

## Individual commands

Run from the project root. Use the original POM unchanged. JaCoCo runs on the existing tests alone.

```bash
B="$PWD/docs/baseline"
W=$(mktemp -d)
git archive aafa5b08990dd978252702cd1b0349a725ce3448 | tar -xf - -C "$W"
cd "$W"
shasum -a 256 -c "$B/raw/tracked.sha256"
mvn -v
mvn -B clean verify
mvn -B org.jacoco:jacoco-maven-plugin:0.8.14:prepare-agent test org.jacoco:jacoco-maven-plugin:0.8.14:report
cp target/site/jacoco/jacoco.csv .
mkdir diagnostics
javac --release 17 -cp target/classes -d diagnostics "$B/tools/Matches.java" "$B/tools/Probes.java"
CP=target/classes:diagnostics
java -cp "$CP" Probes >/dev/null 2>probes.txt
if test -f "$B/raw/matches.csv"; then java -cp "$CP" Matches "$B/raw/matches.csv"; fi
java -cp "$CP" Matches >matches.csv 2>timing.txt
java -cp "$CP" Matches matches.csv
python3 "$B/tools/report.py"
```

For interactive manual play use `mvn javafx:run` in the restored directory. For the measured JavaFX path on Apple Silicon use `DESKTOP=1 bash "$B/tools/check.sh"`. This adds the JavaFX 21.0.11 mac-aarch64 base/graphics/controls jars from Maven to the module path, compiles Desktop.java with release 17 and launches `java --module-path "$FX" --add-modules javafx.controls -cp "$CP" Desktop "$W/screens"` with the script's paths. Other platforms require the matching native classifier. The driver runs Application.launch(Main.class), fires real buttons and accelerator callbacks, polls for the CPU and closes only game warnings. Leave the window alone during capture. JavaFX Scene.snapshot captures scene content, excluding window chrome. Native-access and Unsafe warnings on JDK 25 are preserved in desktop.txt.

For UI observations only, it retries setup until a MultiTasker is present (up to 50 attempts), uses the first available paid power once across the session, then rolls. It stops with an error if a game exceeds 800 driver actions. Random matches vary and can take minutes or fail to finish. No fixture forces victory. Driver action times are nanoseconds and include modal waits. No UI samples enter the headless results.

## Match protocol and file key

- Serial original Game instances to avoid concurrent static interference. IDs 0–999 per policy alternate SCARER first on even IDs and LAUGHER first on odd. Random roster, station order, deck and dice come from production code. Both seats follow GameController.playComputerTurn eligibility (unfrozen, unused this turn, energy ≥1,500) or both omit voluntary use. Ally powers and all other effects remain enabled. Controller delay and rendering are omitted.
- One completed individual turn includes a frozen skip. A rejected attempt preserves the actor and spent flag and retries, checking eligibility again. Check winner only after a completed turn. A diagnostic guard aborts on more than 10,000 rejections per game and never fired. At 500 record unfinished without declaring a winner. For checkpoint t count winners with turns ≤ t in the same file. Matches are independent across policies, even for equal IDs.
- No seed API exists. Collections.shuffle and a new Random per roll prevent reseeding through Game. Recording runs call Game.playTurn unchanged. For exact outcome replay only, Matches restores recorded actors via reflection, reinitializes stationary order and supplies the consumed card sequence. It calls Board.moveMonster with recorded dice then switches actor on success, using Game.playTurn for frozen skips. It compares every CSV field. This reconstructs observations, excluding unused deck order, lastDiceRoll display and hidden RNG state. Fresh runs should vary.
- roster lists unique first names of seats A/B followed by station order. cards gives zero-based cards.csv row digits in draw order, dice includes rejected rolls and excludes skips. Treat these columns as strings to preserve zeros. a/b are classes, first and team are original roles, winner is class and seat is 1/2 or a dash if unfinished. paid counts voluntary uses. occupancyMismatchOnRetry counts retries where either occupied cell fails identity lookup. pos/end are final positions/energies. sum fields combine both energies at that turn, blank after earlier wins. Summary means divide sums by two for games reaching that checkpoint. p95 is nearest rank. Matchup keys give seat winners or unfinished counts.
