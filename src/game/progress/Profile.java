package game.progress;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Competitive statistics, match history and achievements, kept apart from preferences and lesson
 * progress. Each finished match is counted once: its id is remembered, so a reload, a second
 * continue from an old save or a repeated results screen cannot count it again, while a rematch
 * gets a new id.
 */
public final class Profile {
    public static final String FORMAT = "profile";
    public static final int VERSION = 1;
    static final int HISTORY = 30;
    static final int REMEMBERED = 400;

    /** Played and won counts for one monster, class, team or mode. */
    public record Tally(int played, int won) {
        public int percent() { return played == 0 ? 0 : Math.round(100f * won / played); }
        Tally add(boolean win) { return new Tally(played + 1, won + (win ? 1 : 0)); }
    }

    /** What recording one match changed. {@code counted} is false for a match recorded before. */
    public record Outcome(boolean counted, List<Achievement> unlocked, boolean fastest, boolean highest) {
        /** The statistics file could not be written, so nothing was counted or unlocked. */
        public static final Outcome NOT_STORED = new Outcome(false, List.of(), false, false);
    }

    private int played, won, computerPlayed, computerWon;
    private int fastestTurns;
    private long fastestMillis;
    private int peakEnergy, powers, cards, doors;
    private final Map<String, Tally> monsters = new TreeMap<>();
    private final Map<String, Tally> classes = new TreeMap<>();
    private final Map<String, Tally> teams = new TreeMap<>();
    private final Map<String, Tally> modes = new TreeMap<>();
    private final Deque<MatchSummary> history = new ArrayDeque<>();
    private final Map<Achievement, Long> unlocked = new EnumMap<>(Achievement.class);
    private final LinkedHashSet<String> recorded = new LinkedHashSet<>();
    private Storage.Status status = Storage.Status.MISSING;
    private String notice = "";

    public static Path file() { return Storage.home().resolve("profile.stats"); }

    public static Profile load() { return load(file()); }

    /** Never fails: a damaged file with no usable backup starts a fresh profile and says so. */
    public static Profile load(Path file) {
        Storage.Loaded loaded = Storage.read(file, FORMAT, VERSION);
        Profile profile = new Profile();
        profile.status = loaded.status();
        profile.notice = loaded.message();
        if (!loaded.usable()) {
            if (loaded.status() == Storage.Status.MISSING) profile.notice = "";
            else profile.notice = loaded.message() + " Statistics start fresh; the old file is kept beside the new one.";
            return profile;
        }
        try {
            profile.read(loaded.data());
        } catch (RuntimeException invalid) {
            Profile fresh = new Profile();
            fresh.status = Storage.Status.DAMAGED;
            fresh.notice = "The statistics file is incomplete (" + invalid.getMessage() + "). Statistics start fresh.";
            return fresh;
        }
        return profile;
    }

    public Storage.Status status() { return status; }
    /** A sentence for the statistics screen when the file was recovered or replaced, else empty. */
    public String notice() { return notice; }

    /**
     * Counts a finished match in the player's file. A match that cannot be written is not counted, so no
     * achievement is announced that would be gone at the next start.
     */
    public static Outcome add(MatchSummary match) {
        Profile profile = load();
        Outcome outcome = profile.record(match);
        if (!outcome.counted()) return outcome;
        try {
            profile.save();
            return outcome;
        } catch (IOException failure) {
            System.err.println("Could not save statistics: " + failure);
            return Outcome.NOT_STORED;
        }
    }

    public Outcome record(MatchSummary match) {
        if (recorded.contains(match.id())) return new Outcome(false, List.of(), false, false);
        recorded.add(match.id());
        while (recorded.size() > REMEMBERED) recorded.remove(recorded.iterator().next());
        played++;
        if (match.won()) won++;
        if (match.againstComputer()) {
            computerPlayed++;
            if (match.won()) computerWon++;
        }
        monsters.merge(match.monster(), new Tally(0, 0).add(match.won()), (a, b) -> a.add(match.won()));
        classes.merge(match.monsterClass(), new Tally(0, 0).add(match.won()), (a, b) -> a.add(match.won()));
        teams.merge(match.team(), new Tally(0, 0).add(match.won()), (a, b) -> a.add(match.won()));
        modes.merge(match.mode(), new Tally(0, 0).add(match.won()), (a, b) -> a.add(match.won()));
        boolean fastest = false;
        if (match.won() && (fastestTurns == 0 || match.turns() < fastestTurns
                || match.turns() == fastestTurns && match.millis() < fastestMillis)) {
            fastest = fastestTurns != 0;
            fastestTurns = match.turns();
            fastestMillis = match.millis();
        }
        boolean highest = peakEnergy > 0 && match.peakEnergy() > peakEnergy;
        peakEnergy = Math.max(peakEnergy, match.peakEnergy());
        powers += match.powers();
        cards += match.cardsUsed();
        doors += match.doors();
        history.addFirst(match);
        while (history.size() > HISTORY) history.removeLast();
        List<Achievement> fresh = new ArrayList<>();
        for (Achievement goal : Achievement.values()) {
            if (!unlocked.containsKey(goal) && goal.earned(match, this)) {
                unlocked.put(goal, match.finishedAt());
                fresh.add(goal);
            }
        }
        return new Outcome(true, fresh, fastest, highest);
    }

    public void save() throws IOException { save(file()); }

    public void save(Path file) throws IOException {
        Path kept = Storage.write(file, FORMAT, VERSION, toMap());
        if (kept != null) notice = "An unreadable statistics file was kept as " + kept.getFileName() + ".";
        status = Storage.Status.OK;
    }

    public int played() { return played; }
    public int won() { return won; }
    public int percent() { return played == 0 ? 0 : Math.round(100f * won / played); }
    public int computerPlayed() { return computerPlayed; }
    public int computerWon() { return computerWon; }
    public int fastestTurns() { return fastestTurns; }
    public long fastestMillis() { return fastestMillis; }
    public int peakEnergy() { return peakEnergy; }
    public int powers() { return powers; }
    public int cards() { return cards; }
    public int doors() { return doors; }
    public Map<String, Tally> classes() { return Collections.unmodifiableMap(classes); }
    public Map<String, Tally> monsters() { return Collections.unmodifiableMap(monsters); }
    public Map<String, Tally> modes() { return Collections.unmodifiableMap(modes); }
    public List<MatchSummary> history() { return List.copyOf(history); }
    public Map<Achievement, Long> unlocked() { return Collections.unmodifiableMap(unlocked); }
    public boolean recorded(String matchId) { return recorded.contains(matchId); }

    int teamWins(String team) { return teams.getOrDefault(team, new Tally(0, 0)).won(); }
    int classesWon() { return (int) classes.values().stream().filter(t -> t.won() > 0).count(); }

    /** Most played monster, ties broken by wins then name; empty before the first match. */
    public Optional<String> favorite() {
        return monsters.entrySet().stream().max(Comparator.<Map.Entry<String, Tally>>comparingInt(e -> e.getValue().played())
                .thenComparingInt(e -> e.getValue().won()).thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
                .map(Map.Entry::getKey);
    }

    private Map<String, String> toMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("played", Integer.toString(played));
        map.put("won", Integer.toString(won));
        map.put("computerPlayed", Integer.toString(computerPlayed));
        map.put("computerWon", Integer.toString(computerWon));
        map.put("fastestTurns", Integer.toString(fastestTurns));
        map.put("fastestMillis", Long.toString(fastestMillis));
        map.put("peakEnergy", Integer.toString(peakEnergy));
        map.put("powers", Integer.toString(powers));
        map.put("cards", Integer.toString(cards));
        map.put("doors", Integer.toString(doors));
        map.put("monsters", tallies(monsters));
        map.put("classes", tallies(classes));
        map.put("teams", tallies(teams));
        map.put("modes", tallies(modes));
        int i = 0;
        for (MatchSummary match : history) map.put("history." + i++, match.encode());
        unlocked.forEach((goal, time) -> map.put("achievement." + goal.name(), Long.toString(time)));
        map.put("recorded", String.join(",", recorded));
        return map;
    }

    private void read(Map<String, String> map) {
        played = number(map, "played");
        won = number(map, "won");
        computerPlayed = number(map, "computerPlayed");
        computerWon = number(map, "computerWon");
        fastestTurns = number(map, "fastestTurns");
        fastestMillis = Long.parseLong(map.getOrDefault("fastestMillis", "0"));
        peakEnergy = number(map, "peakEnergy");
        powers = number(map, "powers");
        cards = number(map, "cards");
        doors = number(map, "doors");
        if (won > played || computerWon > computerPlayed || computerPlayed > played)
            throw new IllegalArgumentException("inconsistent totals");
        parse(map.getOrDefault("monsters", ""), monsters);
        parse(map.getOrDefault("classes", ""), classes);
        parse(map.getOrDefault("teams", ""), teams);
        parse(map.getOrDefault("modes", ""), modes);
        for (int i = 0; map.containsKey("history." + i); i++) history.addLast(MatchSummary.decode(map.get("history." + i)));
        for (Achievement goal : Achievement.values()) {
            String time = map.get("achievement." + goal.name());
            if (time != null) unlocked.put(goal, Long.parseLong(time));
        }
        String ids = map.getOrDefault("recorded", "");
        if (!ids.isEmpty()) recorded.addAll(Arrays.asList(ids.split(",")));
    }

    private static int number(Map<String, String> map, String key) {
        int value = Integer.parseInt(map.getOrDefault(key, "0"));
        if (value < 0) throw new IllegalArgumentException("negative " + key);
        return value;
    }

    private static String tallies(Map<String, Tally> tallies) {
        StringJoiner out = new StringJoiner(",");
        tallies.forEach((name, t) -> out.add(name + ":" + t.played() + ":" + t.won()));
        return out.toString();
    }

    private static void parse(String text, Map<String, Tally> into) {
        if (text.isEmpty()) return;
        for (String part : text.split(",")) {
            String[] f = part.split(":");
            if (f.length != 3) throw new IllegalArgumentException("bad tally " + part);
            int p = Integer.parseInt(f[1]), w = Integer.parseInt(f[2]);
            if (p < 0 || w < 0 || w > p) throw new IllegalArgumentException("bad tally " + part);
            into.put(f[0], new Tally(p, w));
        }
    }
}
