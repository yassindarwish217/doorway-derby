package game.sim;

import game.engine.Role;
import game.engine.monsters.MonsterClass;

import java.util.*;
import java.util.function.ToIntFunction;

/**
 * Aggregates match records into the metrics used to judge balance.
 *
 * <p>Definitions used throughout:
 * <ul>
 *   <li>An individual turn is one completed turn: a ROLL, plus MOVE or BRAKE when a choice is
 *       offered, including a frozen skip, a finish recharge or a blocked roll. A power purchase is
 *       part of the turn it precedes. Match length is the winning turn number.</li>
 *   <li>A match with an invariant violation is excluded from every metric and reported under
 *       abnormal outcomes, so a broken match can never count as a win or a length.</li>
 *   <li>Unfinished matches stay in every denominator labelled "of all". Duration statistics that
 *       need a number (mean, p95, max) use finished matches only and say so; the median over all
 *       matches treats unfinished ones as longer than the cap.</li>
 *   <li>Class rates exclude mirror matches, where the class must win exactly half of decisive games.
 *       Win rate = wins / appearances (unfinished count as non-wins); decisive rate = wins / finished
 *       appearances.</li>
 * </ul>
 */
public final class Report {
    private final Experiment experiment;
    private final List<MatchRecord> matches;
    private final List<MatchRecord> anomalous;
    private final Map<String, Object> summary = new LinkedHashMap<>();

    /** Matches with an invariant violation are listed separately and kept out of every metric. */
    public Report(Experiment experiment, List<MatchRecord> matches) {
        this.experiment = experiment;
        this.matches = matches.stream().filter(m -> m.anomaly().isEmpty()).toList();
        this.anomalous = matches.stream().filter(m -> !m.anomaly().isEmpty()).toList();
        build();
    }

    public Map<String, Object> summary() { return summary; }

    /** Matches included in the metrics: all matches without an anomaly. */
    public int size() { return matches.size(); }

    public long finishedWithin(int turns) { return matches.stream().filter(m -> m.finishedWithin(turns)).count(); }

    public long anomalies() { return anomalous.size(); }

    /** Wins over non-mirror appearances, with unfinished matches counted as non-wins. */
    public double classWinRate(MonsterClass type) {
        long appearances = 0, wins = 0;
        for (MatchRecord m : matches) {
            if (m.mirror()) continue;
            for (int s = 1; s <= 2; s++) {
                if (m.seat(s).type() != type) continue;
                appearances++;
                if (m.winnerSeat() == s) wins++;
            }
        }
        return appearances == 0 ? Double.NaN : (double) wins / appearances;
    }

    /** Wins over finished non-mirror appearances. */
    public double classDecisiveRate(MonsterClass type) {
        long appearances = 0, wins = 0;
        for (MatchRecord m : matches) {
            if (m.mirror() || !m.finished()) continue;
            for (int s = 1; s <= 2; s++) {
                if (m.seat(s).type() != type) continue;
                appearances++;
                if (m.winnerSeat() == s) wins++;
            }
        }
        return appearances == 0 ? Double.NaN : (double) wins / appearances;
    }

    public double teamDecisiveRate(Role team) {
        long finished = matches.stream().filter(MatchRecord::finished).count();
        long wins = matches.stream().filter(m -> m.finished() && m.winner().team() == team).count();
        return finished == 0 ? Double.NaN : (double) wins / finished;
    }

    public double firstSeatDecisiveRate() {
        long finished = matches.stream().filter(MatchRecord::finished).count();
        long wins = matches.stream().filter(m -> m.winnerSeat() == 1).count();
        return finished == 0 ? Double.NaN : (double) wins / finished;
    }

    private void build() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("label", experiment.label());
        config.put("design", experiment.design());
        config.put("roster", experiment.roster());
        config.put("blocks", experiment.blocks());
        config.put("seedFirst", experiment.seedBase());
        config.put("seedLast", experiment.seedBase() + experiment.blocks() - 1);
        config.put("strategy", experiment.strategy().name());
        config.put("versus", experiment.versus() == null ? "none" : experiment.versus().name());
        config.put("turnCap", experiment.maxTurns());
        config.put("rules", experiment.rules().values());
        summary.put("config", config);
        summary.put("definitions", List.of(
                "Individual turn: one completed turn (ROLL, plus MOVE or BRAKE when a choice is offered), including frozen skips, finish recharges and blocked rolls. A power purchase is part of the turn.",
                "Match length: number of the winning individual turn. Unfinished matches reached the cap and have no winner.",
                "'of all' rates keep unfinished matches in the denominator; 'decisive' rates use finished matches.",
                "Mean, p95 and max length use finished matches only. Median over all treats unfinished as longer than the cap.",
                "Class rates exclude mirror matches. Pairs are the same seed and monsters with the seats swapped."));

        summary.put("completion", completion());
        summary.put("classes", classes());
        summary.put("monsters", monsters());
        summary.put("teams", teams());
        summary.put("seats", seats());
        summary.put("matchups", matchups());
        summary.put("energyProgression", progression());
        summary.put("economyPerAppearance", economy());
        summary.put("comebacks", comebacks());
        summary.put("cards", cards());
        if (experiment.versus() != null) summary.put("strategies", strategies());
        summary.put("abnormal", abnormal());
    }

    private Map<String, Object> completion() {
        Map<String, Object> c = new LinkedHashMap<>();
        int n = matches.size();
        long finished = matches.stream().filter(MatchRecord::finished).count();
        c.put("matches", n);
        c.put("excludedAnomalies", anomalous.size());
        c.put("finished", finished);
        c.put("unfinishedAtCap", n - finished);
        Map<String, Object> within = new LinkedHashMap<>();
        for (int t : new int[]{60, 100, 150, 200, 300, 500, experiment.maxTurns()}) {
            if (t > experiment.maxTurns()) continue;
            long k = finishedWithin(t);
            within.put(String.valueOf(t), map("finished", k, "percentOfAll", pct(k, n)));
        }
        c.put("finishedWithinTurns", within);
        int[] lengths = matches.stream().filter(MatchRecord::finished).mapToInt(MatchRecord::turns).sorted().toArray();
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("finishedMean", lengths.length == 0 ? null : Arrays.stream(lengths).average().orElse(0));
        d.put("finishedMedian", lengths.length == 0 ? null : percentile(lengths, 50));
        d.put("finishedP95", lengths.length == 0 ? null : percentile(lengths, 95));
        d.put("finishedMax", lengths.length == 0 ? null : lengths[lengths.length - 1]);
        d.put("medianOfAll", medianOfAll());
        c.put("lengthTurns", d);
        return c;
    }

    private String medianOfAll() {
        int n = matches.size();
        if (n == 0) return "n/a";
        int[] all = matches.stream().mapToInt(m -> m.finished() ? m.turns() : Integer.MAX_VALUE).sorted().toArray();
        int median = all[(n - 1) / 2]; // lower median when n is even
        return median == Integer.MAX_VALUE ? ">" + experiment.maxTurns() : String.valueOf(median);
    }

    private Map<String, Object> classes() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (MonsterClass type : MonsterClass.values()) {
            long appearances = 0, wins = 0, finished = 0, mirrors = 0;
            for (MatchRecord m : matches) {
                if (m.mirror()) {
                    if (m.first().type() == type) mirrors++;
                    continue;
                }
                for (int s = 1; s <= 2; s++) {
                    if (m.seat(s).type() != type) continue;
                    appearances++;
                    if (m.finished()) finished++;
                    if (m.winnerSeat() == s) wins++;
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("appearances", appearances);
            row.put("wins", wins);
            row.put("unfinishedAppearances", appearances - finished);
            row.put("winRateOfAll", ratio(wins, appearances));
            row.put("decisiveWinRate", ratio(wins, finished));
            row.put("mirrorMatches", mirrors);
            result.put(type.displayName(), row);
        }
        return result;
    }

    /** Individual roster entries, which differ in starting energy within a class. Mirrors included. */
    private Map<String, Object> monsters() {
        Map<String, long[]> table = new TreeMap<>();
        for (MatchRecord m : matches) {
            for (int s = 1; s <= 2; s++) {
                MatchRecord.Seat seat = m.seat(s);
                long[] row = table.computeIfAbsent(seat.monster() + " (" + seat.type().displayName() + ", "
                        + seat.team() + ", start " + seat.startEnergy() + ")", k -> new long[3]);
                row[0]++;
                if (m.finished()) row[1]++;
                if (m.winnerSeat() == s) row[2]++;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        table.forEach((name, row) -> result.put(name, map("appearances", row[0], "wins", row[2],
                "decisiveWinRate", ratio(row[2], row[1]))));
        return result;
    }

    private Map<String, Object> teams() {
        Map<String, Object> result = new LinkedHashMap<>();
        long n = matches.size(), finished = matches.stream().filter(MatchRecord::finished).count();
        for (Role team : Role.values()) {
            long wins = matches.stream().filter(m -> m.finished() && m.winner().team() == team).count();
            result.put(team.name(), map("wins", wins, "rateOfAll", ratio(wins, n), "decisiveRate", ratio(wins, finished)));
        }
        return result;
    }

    private Map<String, Object> seats() {
        Map<String, Object> result = new LinkedHashMap<>();
        long n = matches.size(), finished = matches.stream().filter(MatchRecord::finished).count();
        long first = matches.stream().filter(m -> m.winnerSeat() == 1).count();
        result.put("firstSeatWins", first);
        result.put("secondSeatWins", finished - first);
        result.put("firstSeatRateOfAll", ratio(first, n));
        result.put("firstSeatDecisiveRate", ratio(first, finished));
        Map<Integer, List<MatchRecord>> pairs = new TreeMap<>();
        for (MatchRecord m : matches) pairs.computeIfAbsent(m.pair(), k -> new ArrayList<>()).add(m);
        int firstBoth = 0, secondBoth = 0, sameMonsterBoth = 0, oneUnfinished = 0, bothUnfinished = 0;
        for (List<MatchRecord> p : pairs.values()) {
            if (p.size() != 2) continue;
            MatchRecord a = p.get(0), b = p.get(1);
            if (!a.finished() && !b.finished()) { bothUnfinished++; continue; }
            if (!a.finished() || !b.finished()) { oneUnfinished++; continue; }
            if (a.winnerSeat() == 1 && b.winnerSeat() == 1) firstBoth++;
            else if (a.winnerSeat() == 2 && b.winnerSeat() == 2) secondBoth++;
            else sameMonsterBoth++;
        }
        Map<String, Object> paired = new LinkedHashMap<>();
        paired.put("pairs", pairs.size());
        paired.put("sameMonsterWonBothSeats", sameMonsterBoth);
        paired.put("firstSeatWonBoth", firstBoth);
        paired.put("secondSeatWonBoth", secondBoth);
        paired.put("oneUnfinished", oneUnfinished);
        paired.put("bothUnfinished", bothUnfinished);
        result.put("pairedSeatSwaps", paired);
        return result;
    }

    private Map<String, Object> matchups() {
        Map<String, long[]> table = new TreeMap<>();
        for (MatchRecord m : matches) {
            String key = m.scarer().type().displayName() + " (SCARER) vs " + m.laugher().type().displayName()
                    + " (LAUGHER) [" + m.design().replaceAll(".*/", "") + "]";
            long[] row = table.computeIfAbsent(key, k -> new long[5]);
            row[0]++;
            if (m.finished() && m.winner().team() == Role.SCARER) row[1]++;
            if (m.finished() && m.winner().team() == Role.LAUGHER) row[2]++;
            if (!m.finished()) row[3]++;
            if (m.winnerSeat() == 1) row[4]++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        table.forEach((key, row) -> {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("matches", row[0]);
            r.put("scarerWins", row[1]);
            r.put("laugherWins", row[2]);
            r.put("unfinished", row[3]);
            r.put("firstSeatWins", row[4]);
            r.put("scarerDecisiveRate", ratio(row[1], row[1] + row[2]));
            result.put(key, r);
        });
        return result;
    }

    private Map<String, Object> progression() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int c = 0; c < MatchRecord.CHECKPOINTS.length; c++) {
            if (MatchRecord.CHECKPOINTS[c] > experiment.maxTurns()) break;
            long running = 0, sum = 0, winnerSum = 0, loserSum = 0, decided = 0;
            for (MatchRecord m : matches) {
                int[] e = m.energyAt()[c];
                if (e[0] < 0) continue;
                if (m.finished() && m.turns() < MatchRecord.CHECKPOINTS[c]) continue;
                running++;
                sum += e[0] + e[1];
                if (m.finished()) {
                    decided++;
                    winnerSum += e[m.winnerSeat() - 1];
                    loserSum += e[2 - m.winnerSeat()];
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("matchesRunning", running);
            row.put("meanEnergyPerPlayer", running == 0 ? null : sum / (2.0 * running));
            row.put("eventualWinnerMean", decided == 0 ? null : (double) winnerSum / decided);
            row.put("eventualLoserMean", decided == 0 ? null : (double) loserSum / decided);
            result.put("turn" + MatchRecord.CHECKPOINTS[c], row);
        }
        return result;
    }

    private Map<String, Object> economy() {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, ToIntFunction<MatchRecord.Seat>> fields = new LinkedHashMap<>();
        fields.put("startEnergy", MatchRecord.Seat::startEnergy);
        fields.put("doorGain", MatchRecord.Seat::gained);
        fields.put("doorAndSockLoss", MatchRecord.Seat::lost);
        fields.put("powerPayments", MatchRecord.Seat::paid);
        fields.put("finishRecharge", MatchRecord.Seat::recharged);
        fields.put("rechargeTurns", MatchRecord.Seat::recharges);
        fields.put("stolenIn", MatchRecord.Seat::stolenIn);
        fields.put("stolenOut", MatchRecord.Seat::stolenOut);
        fields.put("rewardingDoors", MatchRecord.Seat::doorsGained);
        fields.put("damagingDoorsAndSocks", MatchRecord.Seat::doorsLost);
        fields.put("powersBought", MatchRecord.Seat::powers);
        fields.put("allyPowers", MatchRecord.Seat::allyPowers);
        fields.put("boostedMoves", MatchRecord.Seat::boostedMoves);
        fields.put("cardsDrawn", MatchRecord.Seat::draws);
        fields.put("movementChoices", MatchRecord.Seat::choices);
        fields.put("brakesChosen", MatchRecord.Seat::brakes);
        fields.put("underfundedFinishVisits", MatchRecord.Seat::finishVisits);
        fields.put("lapsFromFinish", MatchRecord.Seat::laps);
        fields.put("blockedRolls", MatchRecord.Seat::blocked);
        fields.put("frozenSkips", MatchRecord.Seat::skips);
        for (MonsterClass type : MonsterClass.values()) {
            List<MatchRecord.Seat> seats = new ArrayList<>();
            for (MatchRecord m : matches) for (int s = 1; s <= 2; s++) if (m.seat(s).type() == type) seats.add(m.seat(s));
            if (seats.isEmpty()) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("appearances", seats.size());
            fields.forEach((name, f) -> row.put(name, seats.stream().mapToInt(f).average().orElse(0)));
            result.put(type.displayName(), row);
        }
        return result;
    }

    /** Share of finished matches won by the player who trailed in energy at a checkpoint. */
    private Map<String, Object> comebacks() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int c = 0; c < MatchRecord.CHECKPOINTS.length; c++) {
            int turn = MatchRecord.CHECKPOINTS[c];
            if (turn != 20 && turn != 40 && turn != 60) continue;
            long decided = 0, trailerWon = 0;
            for (MatchRecord m : matches) {
                if (!m.finished() || m.turns() < turn) continue;
                int[] e = m.energyAt()[c];
                if (e[0] < 0 || e[0] == e[1]) continue;
                decided++;
                int trailer = e[0] < e[1] ? 1 : 2;
                if (m.winnerSeat() == trailer) trailerWon++;
            }
            result.put("energyTrailerWonFromTurn" + turn, map("matches", decided, "rate", ratio(trailerWon, decided)));
        }
        return result;
    }

    private Map<String, Object> cards() {
        Map<String, long[]> table = new TreeMap<>();
        for (MatchRecord m : matches) {
            for (MatchRecord.CardUse use : m.cards()) {
                long[] row = table.computeIfAbsent(use.card(), k -> new long[5]);
                row[0]++;
                row[1] += use.energySwing();
                row[2] += use.positionSwing();
                if (m.finished()) {
                    row[3]++;
                    if (m.winnerSeat() == use.seat()) row[4]++;
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        table.forEach((card, row) -> {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put(experiment.rules().holdsCards() ? "resolutionsIncludingTrades" : "draws", row[0]);
            r.put("meanEnergySwing", (double) row[1] / row[0]);
            r.put("meanPositionSwing", (double) row[2] / row[0]);
            r.put("drawerDecisiveWinRate", ratio(row[4], row[3]));
            result.put(card, r);
        });
        return result;
    }

    /**
     * Head-to-head: the focus strategy against the versus strategy, each on both teams and seats.
     * Rates are of decisive matches with a Wilson 95% interval; rows split them by the focus seat's
     * team, class and seat order, and pairs compare the two seat orders of the same seed and monsters.
     */
    private Map<String, Object> strategies() {
        Map<String, long[]> rows = new LinkedHashMap<>();   // matches, finished, focus wins
        Map<Integer, int[]> pairs = new TreeMap<>();
        for (MatchRecord m : matches) {
            if (m.focusSeat() == 0) continue;
            MatchRecord.Seat focus = m.seat(m.focusSeat());
            for (String key : List.of("all", "team " + focus.team(), "class " + focus.type().displayName(),
                    m.focusSeat() == 1 ? "moving first" : "moving second")) {
                long[] row = rows.computeIfAbsent(key, k -> new long[3]);
                row[0]++;
                if (m.finished()) row[1]++;
                if (m.winnerSeat() == m.focusSeat()) row[2]++;
            }
            int[] pair = pairs.computeIfAbsent(m.pair(), k -> new int[2]);
            pair[0]++;
            if (m.winnerSeat() == m.focusSeat()) pair[1]++;
        }
        Map<String, Object> table = new LinkedHashMap<>();
        rows.forEach((key, row) -> {
            double[] ci = wilson(row[2], row[1]);
            table.put(key, map("matches", row[0], "finished", row[1], "focusWins", row[2],
                    "focusDecisiveRate", ratio(row[2], row[1]), "ci95Low", ci[0], "ci95High", ci[1]));
        });
        long both = 0, split = 0, neither = 0;
        for (int[] pair : pairs.values()) {
            if (pair[0] != 2) continue;
            if (pair[1] == 2) both++;
            else if (pair[1] == 1) split++;
            else neither++;
        }
        long[] all = rows.getOrDefault("all", new long[3]);
        return map("focus", experiment.strategy().name(), "versus", experiment.versus().name(), "matches", all[0],
                "focusWins", all[2], "focusDecisiveRate", ratio(all[2], all[1]), "rows", table,
                "seatSwapPairs", map("focusWonBoth", both, "split", split, "focusLostBoth", neither));
    }

    /** Wilson score interval at 95% for wins out of n. */
    static double[] wilson(long wins, long n) {
        if (n == 0) return new double[]{Double.NaN, Double.NaN};
        double z = 1.959964, p = (double) wins / n, z2 = z * z / n;
        double centre = (p + z2 / 2) / (1 + z2);
        double half = z * Math.sqrt(p * (1 - p) / n + z * z / (4.0 * n * n)) / (1 + z2);
        return new double[]{centre - half, centre + half};
    }

    /** Wilson 95% interval of {@link #focusDecisiveRate()}. */
    public double[] focusInterval() {
        long finished = 0, wins = 0;
        for (MatchRecord m : matches) {
            if (m.focusSeat() == 0 || !m.finished()) continue;
            finished++;
            if (m.winnerSeat() == m.focusSeat()) wins++;
        }
        return wilson(wins, finished);
    }

    public double focusDecisiveRate() {
        long finished = 0, wins = 0;
        for (MatchRecord m : matches) {
            if (m.focusSeat() == 0 || !m.finished()) continue;
            finished++;
            if (m.winnerSeat() == m.focusSeat()) wins++;
        }
        return ratio(wins, finished);
    }

    private Map<String, Object> abnormal() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> examples = new ArrayList<>();
        for (MatchRecord m : anomalous)
            if (examples.size() < 10) examples.add("match " + m.id() + " seed " + m.seed() + ": " + m.anomaly());
        result.put("invariantViolations", anomalies());
        result.put("examples", examples);
        result.put("unfinishedAtCap", matches.stream().filter(m -> !m.finished()).count());
        result.put("longerThan150", matches.stream().filter(m -> !m.finishedWithin(150)).count());
        result.put("longestFinished", matches.stream().filter(MatchRecord::finished).mapToInt(MatchRecord::turns).max().orElse(0));
        result.put("matchesWithThreeOrMoreUnderfundedFinishVisits", matches.stream()
                .filter(m -> m.first().finishVisits() + m.second().finishVisits() >= 3).count());
        return result;
    }

    /** Insertion-ordered map, so reports are byte-for-byte reproducible. */
    static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) result.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return result;
    }

    static double ratio(long part, long whole) { return whole == 0 ? Double.NaN : (double) part / whole; }

    static double pct(long part, long whole) { return whole == 0 ? Double.NaN : 100.0 * part / whole; }

    /** Nearest-rank percentile of sorted values. */
    static int percentile(int[] sorted, int p) {
        int rank = (int) Math.ceil(p / 100.0 * sorted.length);
        return sorted[Math.max(0, rank - 1)];
    }
}
