package game.gui.controller;

import game.ai.Difficulty;
import game.engine.Game;
import game.engine.Role;
import game.engine.Rules;
import game.engine.monsters.MonsterClass;

/** Setup choices stay attached to each participant even when the rival opens the match. */
public record MatchOptions(Role team, MonsterClass hero, MonsterClass rival, Difficulty difficulty,
                           boolean rivalOpens, Rules rules, String firstName, String secondName) {
    public MatchOptions(Role team, MonsterClass hero, MonsterClass rival, Difficulty difficulty, boolean rivalOpens) {
        this(team, hero, rival, difficulty, rivalOpens, Rules.CLASSIC, "", "");
    }

    public MatchOptions {
        firstName = firstName.strip();
        secondName = secondName.strip();
        if (firstName.length() > 12 || secondName.length() > 12
                || !firstName.isEmpty() && firstName.equalsIgnoreCase(secondName))
            throw new IllegalArgumentException("Choose distinct names of up to 12 characters.");
    }

    public String seat(boolean first) {
        if (first) return firstName.isEmpty() ? difficulty == null ? "Player 1" : "You" : firstName;
        if (difficulty != null) return difficulty.displayName() + " CPU";
        return secondName.isEmpty() ? "Player 2" : secondName;
    }

    /** True when both seats would show the same name, typed or default, so turns could not be told apart. */
    public static boolean sameSeats(String firstName, String secondName, Difficulty difficulty) {
        String first = firstName.strip(), second = secondName.strip();
        if (first.isEmpty()) first = difficulty == null ? "Player 1" : "You";
        if (difficulty != null) second = difficulty.displayName() + " CPU";
        else if (second.isEmpty()) second = "Player 2";
        return first.equalsIgnoreCase(second);
    }

    /** The same choices on today's rules, for a rematch after continuing a match saved by an older version. */
    public MatchOptions current() {
        return new MatchOptions(team, hero, rival, difficulty, rivalOpens, Rules.named(rules.name()), firstName, secondName);
    }

    public static MatchOptions defaults() {
        return new MatchOptions(Role.SCARER, null, null, Difficulty.MEDIUM, false);
    }

    public Game.Setup setup(long seed) {
        return rivalOpens
                ? new Game.Setup(team.opposite(), seed, rules, rival, hero)
                : new Game.Setup(team, seed, rules, hero, rival);
    }
}
