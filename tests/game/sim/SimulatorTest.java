package game.sim;

import game.engine.*;
import game.engine.monsters.MonsterClass;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** The balance simulator: schedule, integrity audit, reproducibility and the Classic balance gate. */
class SimulatorTest {
    private static Content content() throws Exception { return Content.load(); }

    private static Experiment experiment(Rules rules, Experiment.Design design, Experiment.Roster roster,
                                         int blocks, long seed, Strategy strategy, Strategy versus, int cap) {
        return new Experiment("test", rules, design, roster, blocks, seed, strategy, versus, cap);
    }

    /** Takes a random legal action every time, including random brakes: a fuzzer for the audit. */
    private static Strategy random(long seed) {
        return Strategy.named("RANDOM", new java.util.function.Function<>() {
            final Map<Game, SplittableRandom> streams = Collections.synchronizedMap(new IdentityHashMap<>());
            @Override public Game.Action apply(Game game) {
                SplittableRandom r = streams.computeIfAbsent(game, g -> new SplittableRandom(seed + g.getSeed()));
                List<Game.Action> legal = new ArrayList<>();
                for (Game.Action a : Game.Action.values()) if (game.can(a)) legal.add(a);
                return legal.get(r.nextInt(legal.size()));
            }
        });
    }

    @Test void matrixPlaysEveryRosterPairingFromBothSeatsWithOneSeedPerBlock() throws Exception {
        var schedule = experiment(Rules.CLASSIC, Experiment.Design.MATRIX, Experiment.Roster.BOTH, 2, 50,
                Strategy.CPU, null, 150).schedule(content());
        // Each team fields every class, including same-class matches.
        assertEquals(2 * 2 * 16 * 2, schedule.size());
        for (int i = 0; i < schedule.size(); i += 2) {
            var a = schedule.get(i).setup();
            var b = schedule.get(i + 1).setup();
            assertEquals(schedule.get(i).pair(), schedule.get(i + 1).pair());
            assertNotEquals(a.side(), b.side());
            assertEquals(a.seed(), b.seed());
            assertEquals(a.playerClass(), b.opponentClass());
            assertEquals(a.opponentClass(), b.playerClass());
        }
        assertTrue(schedule.stream().allMatch(s -> s.setup().seed() == 50 || s.setup().seed() == 51));
        assertTrue(schedule.stream().anyMatch(s -> s.rosterName().equals("mirrored")
                && s.setup().side() == Role.SCARER && s.setup().playerClass() == MonsterClass.DASHER),
                "the mirrored roster puts a Dasher on the Scarer team");
        assertTrue(schedule.stream().anyMatch(s -> s.rosterName().equals("standard")
                && s.setup().side() == Role.SCARER && s.setup().playerClass() == MonsterClass.DASHER));
    }

    @Test void sampledDesignPicksMonstersLikeTheDesktopGame() throws Exception {
        Content content = content();
        var matches = experiment(Rules.CLASSIC, Experiment.Design.SAMPLED, Experiment.Roster.STANDARD, 6, 900,
                Strategy.CPU, null, 400).run(content);
        assertEquals(12, matches.size());
        for (MatchRecord m : matches) {
            Role side = m.first().team();
            Game desktop = new Game(side, m.seed(), Rules.CLASSIC);
            assertEquals(desktop.getPlayer().getName(), m.first().monster());
            assertEquals(desktop.getOpponent().getName(), m.second().monster());
        }
    }

    @Test void identicalConfigurationsGiveIdenticalReports() throws Exception {
        Content content = content();
        Experiment e = experiment(Rules.CLASSIC, Experiment.Design.MATRIX, Experiment.Roster.BOTH, 3, 77,
                Strategy.CPU, null, 400);
        String first = Json.write(new Report(e, e.run(content)).summary());
        String second = Json.write(new Report(e, e.run(content)).summary());
        assertEquals(first, second);
        String other = Json.write(new Report(e, experiment(Rules.CLASSIC, Experiment.Design.MATRIX,
                Experiment.Roster.BOTH, 3, 78, Strategy.CPU, null, 400).run(content)).summary());
        assertNotEquals(first, other);
        // Thread count cannot change anything: the same run on a one-thread pool.
        java.util.concurrent.ForkJoinPool single = new java.util.concurrent.ForkJoinPool(1);
        try {
            String serial = single.submit(() -> Json.write(new Report(e, e.run(content)).summary())).get();
            assertEquals(first, serial);
        } finally {
            single.shutdown();
        }
    }

    @Test void anomalousMatchesAreExcludedFromEveryMetric() throws Exception {
        Experiment e = experiment(Rules.CLASSIC, Experiment.Design.SAMPLED, Experiment.Roster.STANDARD, 4, 300,
                Strategy.CPU, null, 400);
        var clean = e.run(content());
        MatchRecord m = clean.get(0);
        assertNotEquals(0, m.winnerSeat());
        // A record that claims a win but carries an anomaly, as a buggy audit target would produce.
        MatchRecord broken = new MatchRecord(m.id(), m.seed(), m.pair(), m.design(), m.first(), m.second(),
                m.winnerSeat(), m.turns(), m.energyAt(), m.cards(), "forced", m.focusSeat());
        List<MatchRecord> mixed = new ArrayList<>(clean.subList(1, clean.size()));
        mixed.add(broken);
        Report withBroken = new Report(e, mixed);
        Report without = new Report(e, clean.subList(1, clean.size()));
        assertEquals(1, withBroken.anomalies());
        assertEquals(without.size(), withBroken.size());
        assertEquals(without.firstSeatDecisiveRate(), withBroken.firstSeatDecisiveRate());
        assertEquals(Json.write(without.summary().get("classes")), Json.write(withBroken.summary().get("classes")));
        assertTrue(Json.write(withBroken.summary()).contains("forced"));
    }

    @Test void unfinishedMatchesAreNeverWinsAndStayInTheTotals() throws Exception {
        Experiment e = experiment(Rules.CLASSIC, Experiment.Design.MATRIX, Experiment.Roster.STANDARD, 2, 1,
                Strategy.CPU, null, 12);
        var matches = e.run(content());
        Report report = new Report(e, matches);
        assertEquals(64, report.size());
        for (MatchRecord m : matches) {
            assertEquals("", m.anomaly());
            assertEquals(0, m.winnerSeat(), "no Classic match ends within 12 turns");
            assertNull(m.winner());
            assertEquals(12, m.turns());
        }
        assertEquals(0, report.finishedWithin(150));
        assertEquals(0.0, report.classWinRate(MonsterClass.DYNAMO));
        assertTrue(Double.isNaN(report.classDecisiveRate(MonsterClass.DYNAMO)));
        assertTrue(Double.isNaN(report.firstSeatDecisiveRate()));
    }

    @Test void illegalStrategyIsReportedAsAnAnomalyNotPlayedThrough() throws Exception {
        Strategy cheat = Strategy.named("CHEAT", g -> Game.Action.POWER);
        MatchRunner runner = new MatchRunner(content(), 200);
        MatchRecord m = runner.run(0, 0, "test", new Game.Setup(Role.SCARER, 3, Rules.CLASSIC), cheat, cheat);
        assertEquals(0, m.winnerSeat());
        assertTrue(m.anomaly().startsWith("Strategy CHEAT chose rejected POWER"), m.anomaly());
    }

    @Test void randomPlayUnderBothRulesetsPassesTheLedgerAudit() throws Exception {
        Content content = content();
        int turns = 0, choices = 0;
        for (Rules rules : List.of(Rules.CLASSIC, Rules.ORIGINAL)) {
            for (int seed = 0; seed < 120; seed++) {
                MatchRunner runner = new MatchRunner(content, 300);
                Strategy r = random(seed);
                MatchRecord m = runner.run(seed, seed, "fuzz", new Game.Setup(Role.values()[seed % 2], seed, rules), r, r);
                assertEquals("", m.anomaly(), "seed " + seed + " " + rules.name());
                turns += m.turns();
                choices += m.first().choices() + m.second().choices();
            }
        }
        assertTrue(turns > 20_000, "fuzzed " + turns + " turns");
        assertTrue(choices > 1_000, "exercised " + choices + " brake choices");
        System.out.printf("fuzz turns=%d choices=%d%n", turns, choices);
    }

    @Test void classicMatchesReplayAndRestoreMidChoice() throws Exception {
        for (long seed = 0; seed < 25; seed++) {
            Game original = new Game(Role.values()[(int) (seed % 2)], seed, Rules.CLASSIC);
            Game repeated = new Game(Role.values()[(int) (seed % 2)], seed, Rules.CLASSIC);
            Game restored = null;
            while (original.getWinner() == null && original.getTurnNumber() <= 400) {
                if (restored == null && original.getChoice() != null) {
                    restored = original.snapshot().restore();
                    assertEquals(original.getChoice(), restored.getChoice());
                }
                Game.Action a = ComputerPolicy.choose(original);
                var result = original.submit(original.command(a));
                assertTrue(result.accepted());
                assertEquals(result.events(), repeated.submit(repeated.command(a)).events());
                if (restored != null) assertEquals(result.events(), restored.submit(restored.command(a)).events());
            }
            assertNotNull(original.getWinner(), "seed " + seed);
            assertNotNull(restored, "seed " + seed + " offered a brake choice");
            assertEquals(original.getWinner().getName(), repeated.getWinner().getName());
            assertEquals(original.getWinner().getName(), restored.getWinner().getName());
        }
    }

    @Test void percentileUsesNearestRank() {
        int[] sorted = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        assertEquals(5, Report.percentile(sorted, 50));
        assertEquals(10, Report.percentile(sorted, 95));
        assertEquals(1, Report.percentile(sorted, 1));
        assertEquals(10, Report.percentile(sorted, 100));
    }

    @Test void versusRunsGiveEachStrategyBothTeamsAndBothSeats() throws Exception {
        Experiment e = experiment(Rules.CLASSIC, Experiment.Design.SAMPLED, Experiment.Roster.STANDARD, 2, 10,
                Strategy.CPU, Strategy.ROLL_ONLY, 300);
        var matches = e.run(content());
        assertEquals(8, matches.size());
        assertEquals(4, matches.stream().filter(m -> m.focusSeat() == 1).count());
        assertEquals(4, matches.stream().filter(m -> m.focusSeat() == 2).count());
        assertEquals(2, matches.stream().filter(m -> m.focusSeat() == 1 && m.first().team() == Role.SCARER).count());
    }

    @Test void commandLineWritesReproducibleSummaryReportAndRows(@TempDir Path dir) throws Exception {
        String[] args = {"--rules", "ORIGINAL", "--set", "finishRecharge=150", "--sweep", "powerupCost=350,500",
                "--design", "sampled", "--blocks", "3", "--seed", "40", "--turn-cap", "300", "--out", dir.toString(), "--matches"};
        BalanceSimulator.main(args);
        Path run = dir.resolve("powerupCost=350");
        String summary = Files.readString(run.resolve("summary.json"));
        assertTrue(summary.contains("\"finishRecharge\": 150"), summary);
        assertTrue(Files.readString(run.resolve("report.md")).startsWith("# Balance run"));
        assertEquals(7, Files.readAllLines(run.resolve("matches.csv")).size());
        assertTrue(Files.exists(dir.resolve("powerupCost=500").resolve("summary.json")));
        BalanceSimulator.main(args);
        assertEquals(summary, Files.readString(run.resolve("summary.json")));
        assertThrows(IllegalArgumentException.class, () -> BalanceSimulator.main(new String[]{"--blocks"}));
        assertThrows(IllegalArgumentException.class, () -> BalanceSimulator.main(new String[]{"--strategy", "NOPE"}));
        assertThrows(IllegalArgumentException.class, () -> BalanceSimulator.main(new String[]{"--set", "nothing=1"}));
    }

    /**
     * Regression gate for the Classic ruleset on seeds that were never used to tune it. The full
     * evidence uses far larger samples (docs/balance); this keeps a quick, deterministic floor.
     */
    @Test void classicBalanceGate() throws Exception {
        Experiment e = experiment(Rules.CLASSIC, Experiment.Design.MATRIX, Experiment.Roster.BOTH, 40, 5_000_001L,
                Strategy.CPU, null, 400);
        Report report = new Report(e, e.run(content()));
        System.out.println(BalanceSimulator.line("gate", report));
        assertEquals(0, report.anomalies());
        assertTrue(report.finishedWithin(150) >= 0.99 * report.size(), report.finishedWithin(150) + "/" + report.size());
        for (MonsterClass type : MonsterClass.values()) {
            double rate = report.classDecisiveRate(type);
            assertTrue(rate >= 0.40 && rate <= 0.60, type + " " + rate);
        }
        assertTrue(Math.abs(report.teamDecisiveRate(Role.SCARER) - 0.5) <= 0.06);
        assertTrue(Math.abs(report.firstSeatDecisiveRate() - 0.5) <= 0.06);
    }

    /** Easy used to win 61 to 66 percent with a Dasher; no class may run away on the simplest level. */
    @ParameterizedTest
    @ValueSource(strings = {"CLASSIC", "STRATEGY", "QUICK"})
    void easyBalanceGate(String mode) throws Exception {
        Experiment e = experiment(Rules.named(mode), Experiment.Design.MATRIX, Experiment.Roster.BOTH, 200, 36_000_001L,
                Strategy.EASY, null, 1000);
        Report report = new Report(e, e.run(content()));
        System.out.println(BalanceSimulator.line("easy gate " + mode, report));
        assertEquals(0, report.anomalies());
        for (MonsterClass type : MonsterClass.values()) {
            double rate = report.classDecisiveRate(type);
            assertTrue(rate >= 0.40 && rate <= 0.60, type + " " + rate);
        }
    }

    /** The second seat's extra energy pays for the lost tempo of a short race, without overpaying it. */
    @ParameterizedTest
    @ValueSource(strings = {"EASY", "MEDIUM"})
    void quickSeatGate(String level) throws Exception {
        Experiment e = experiment(Rules.QUICK, Experiment.Design.SAMPLED, Experiment.Roster.BOTH, 4000, 36_000_001L,
                Strategy.parse(level), null, 1000);
        Report report = new Report(e, e.run(content()));
        System.out.println(BalanceSimulator.line("seat gate " + level, report));
        assertEquals(0.5, report.firstSeatDecisiveRate(), 0.025);
    }
}
