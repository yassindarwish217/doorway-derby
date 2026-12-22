package game.progress;

import game.engine.*;
import game.engine.monsters.MonsterClass;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * An unfinished match, saved only between accepted commands, so a file never holds half an action.
 *
 * <p>The engine is deterministic for a setup and its seed, so the file keeps the setup, the seat and
 * computer choices, and every accepted action in order. Restoring replays those actions through the
 * normal command checks, which rebuilds the deck, discards, hands, door states, statuses and their
 * durations, the pending move-or-brake choice and both random streams exactly. The file also stores
 * the complete {@link Game#state()} reached when it was saved; the replay must arrive at exactly
 * that state or the file is refused as incompatible (for example after the CSV content changed).
 * The computer's own decision stream is restored by skipping the decisions it already applied.
 */
public record SavedMatch(
        String id, long savedAt, Game.Setup setup,
        Role team, MonsterClass hero, MonsterClass rival, String difficulty, boolean rivalOpens,
        String firstName, String secondName,
        long computerSeed, int computerDecisions, long elapsedMillis,
        List<Game.Action> actions, Map<String, String> state) {

    public static final String FORMAT = "match";
    public static final int VERSION = 1;

    public SavedMatch {
        Objects.requireNonNull(id);
        Objects.requireNonNull(setup);
        Objects.requireNonNull(team);
        Objects.requireNonNull(firstName);
        Objects.requireNonNull(secondName);
        if (computerDecisions < 0 || elapsedMillis < 0) throw new IllegalArgumentException("Negative count");
        actions = List.copyOf(actions);
        state = Collections.unmodifiableMap(new LinkedHashMap<>(state));
    }

    public static Path file() { return Storage.home().resolve("match.save"); }

    /** The current save, or why there is none. */
    public record Slot(SavedMatch match, Storage.Status status, String message) {
        public boolean available() { return match != null; }
    }

    public static Slot load() { return load(file()); }

    public static Slot load(Path file) {
        Storage.Loaded loaded = Storage.read(file, FORMAT, VERSION);
        if (!loaded.usable()) return new Slot(null, loaded.status(), loaded.message());
        try {
            return new Slot(fromMap(loaded.data()), loaded.status(), loaded.message());
        } catch (RuntimeException invalid) {
            return new Slot(null, Storage.Status.DAMAGED, "The saved match is incomplete: " + invalid.getMessage());
        }
    }

    public Path save() throws IOException { return save(file()); }

    public Path save(Path file) throws IOException { return Storage.write(file, FORMAT, VERSION, toMap()); }

    /** Rules shown in menus, such as "Classic · turn 14". */
    public String label() {
        return setup.rules().title() + "  ·  turn " + state.getOrDefault("turn", "?")
                + "  ·  " + (difficulty == null ? "local two-player" : difficulty.charAt(0)
                + difficulty.substring(1).toLowerCase() + " computer");
    }

    public record Restored(Game game, List<GameEvent> events) {}

    /**
     * Replays the saved actions on fresh content and verifies the result.
     *
     * @throws IllegalStateException when an action is refused or the replay reaches another state
     */
    public Restored restore(Content content) {
        Game game = new Game(content, setup);
        List<GameEvent> events = new ArrayList<>();
        int index = 0;
        for (Game.Action action : actions) {
            index++;
            if (game.getWinner() != null) throw new IllegalStateException("the match ended before action " + index);
            Game.Result result = game.submit(game.command(action));
            if (!result.accepted())
                throw new IllegalStateException("action " + index + " was refused (" + result.rejection() + ")");
            events.addAll(result.events());
        }
        if (game.getWinner() != null) throw new IllegalStateException("the match is already finished");
        Map<String, String> reached = game.state();
        if (!reached.equals(state)) {
            String field = reached.keySet().stream().filter(k -> !Objects.equals(reached.get(k), state.get(k)))
                    .findFirst().orElse("fields");
            throw new IllegalStateException("the game data changed since it was saved (" + field + " differs)");
        }
        return new Restored(game, events);
    }

    private static final String CODES = "RMBPCT";
    private static final Game.Action[] ORDER = {Game.Action.ROLL, Game.Action.MOVE, Game.Action.BRAKE,
            Game.Action.POWER, Game.Action.PLAY_CARD, Game.Action.TRADE_CARD};

    static char code(Game.Action action) { return CODES.charAt(Arrays.asList(ORDER).indexOf(action)); }

    Map<String, String> toMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("savedAt", Long.toString(savedAt));
        map.put("rules", setup.rules().name());
        map.put("rulesRevision", Integer.toString(setup.rules().revision()));
        map.put("side", setup.side().name());
        map.put("seed", Long.toString(setup.seed()));
        map.put("playerClass", name(setup.playerClass()));
        map.put("opponentClass", name(setup.opponentClass()));
        map.put("team", team.name());
        map.put("hero", name(hero));
        map.put("rival", name(rival));
        map.put("difficulty", difficulty == null ? "none" : difficulty);
        map.put("rivalOpens", Boolean.toString(rivalOpens));
        map.put("firstName", firstName);
        map.put("secondName", secondName);
        map.put("computerSeed", Long.toString(computerSeed));
        map.put("computerDecisions", Integer.toString(computerDecisions));
        map.put("elapsedMillis", Long.toString(elapsedMillis));
        StringBuilder codes = new StringBuilder();
        for (Game.Action action : actions) codes.append(code(action));
        map.put("actions", codes.toString());
        map.put("actionCount", Integer.toString(actions.size()));
        state.forEach((key, value) -> map.put("state." + key, value));
        return map;
    }

    static SavedMatch fromMap(Map<String, String> map) {
        String codes = required(map, "actions");
        if (codes.length() != Integer.parseInt(required(map, "actionCount")))
            throw new IllegalArgumentException("action count differs");
        List<Game.Action> actions = new ArrayList<>();
        for (char c : codes.toCharArray()) {
            int index = CODES.indexOf(c);
            if (index < 0) throw new IllegalArgumentException("unknown action " + c);
            actions.add(ORDER[index]);
        }
        Map<String, String> state = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            if (key.startsWith("state.")) state.put(key.substring(6), value);
        });
        if (state.isEmpty()) throw new IllegalArgumentException("no match state");
        Rules rules = Rules.saved(required(map, "rules"),
                Integer.parseInt(map.getOrDefault("rulesRevision", "1")));
        var setup = new Game.Setup(Role.valueOf(required(map, "side")), Long.parseLong(required(map, "seed")),
                rules, monsterClass(required(map, "playerClass")), monsterClass(required(map, "opponentClass")));
        String difficulty = required(map, "difficulty");
        return new SavedMatch(required(map, "id"), Long.parseLong(required(map, "savedAt")), setup,
                Role.valueOf(required(map, "team")), monsterClass(required(map, "hero")),
                monsterClass(required(map, "rival")), difficulty.equals("none") ? null : difficulty,
                bool(required(map, "rivalOpens")), map.getOrDefault("firstName", ""), map.getOrDefault("secondName", ""),
                Long.parseLong(required(map, "computerSeed")), Integer.parseInt(required(map, "computerDecisions")),
                Long.parseLong(required(map, "elapsedMillis")), actions, state);
    }

    private static boolean bool(String value) {
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("bad flag " + value);
        return Boolean.parseBoolean(value);
    }

    private static String name(MonsterClass type) { return type == null ? "random" : type.name(); }

    private static MonsterClass monsterClass(String value) {
        return value.equals("random") ? null : MonsterClass.valueOf(value);
    }

    private static String required(Map<String, String> map, String key) {
        String value = map.get(key);
        if (value == null) throw new IllegalArgumentException("missing " + key);
        return value;
    }
}
