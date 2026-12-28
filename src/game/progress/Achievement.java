package game.progress;

import java.util.function.BiPredicate;

/**
 * Goals for different play styles and unusual wins. Each is checked once a match is recorded, against
 * that match and the profile including it, so cumulative goals unlock on the match that completes them.
 */
public enum Achievement {
    FIRST_SHIFT("First shift", "Win your first match.", "FINISH",
            (m, p) -> m.won()),
    OVERTIME_BOSS("Overtime boss", "Beat the Hard computer.", "SCARER",
            (m, p) -> m.won() && m.opponent().equals("HARD")),
    BARE_HANDS("Bare hands", "Win without using any power, not even a free one.", "SHIELD",
            (m, p) -> m.won() && m.powers() == 0),
    POWER_PLAY("Power play", "Win after using four or more powers in one match.", "FOCUS",
            (m, p) -> m.won() && m.powers() >= 4),
    CARD_SHARK("Card shark", "Win a Strategy match after using three or more cards.", "CARD",
            (m, p) -> m.won() && m.mode().equals("STRATEGY") && m.cardsUsed() >= 3),
    EXPRESS("Express delivery", "Win a Quick Match in 30 turns or fewer.", "RUSH",
            (m, p) -> m.won() && m.mode().equals("QUICK") && m.turns() <= 30),
    PHOTO_FINISH("Photo finish", "Win while your rival stands on cell 90 or beyond.", "FLAG",
            (m, p) -> m.won() && m.rivalPosition() >= 90),
    COMEBACK("Comeback shift", "Win after trailing by 30 cells or more.", "BELT",
            (m, p) -> m.won() && m.maxDeficit() >= 30),
    SWITCHEROO("Switcheroo", "Win a match in which a swap card put you ahead.", "SCRAMBLE",
            (m, p) -> m.won() && m.swapAhead()),
    COLD_FINISH("Cold finish", "Win while your rival is frozen.", "FROST",
            (m, p) -> m.won() && m.rivalFrozen()),
    SHIELD_WALL("Shield wall", "Block two losses with shields in one match.", "SHIELD",
            (m, p) -> m.blocks() >= 2),
    DOOR_CRAWLER("Door crawler", "Open ten doors in one match.", "LAUGHER",
            (m, p) -> m.doors() >= 10),
    POWERHOUSE("Powerhouse", "Hold 2,500 energy at once.", "ENERGY",
            (m, p) -> m.peakEnergy() >= 2500),
    BOTH_SIDES("Both sides of the door", "Win as a Scarer and as a Laugher.", "SPENT",
            (m, p) -> p.teamWins("SCARER") > 0 && p.teamWins("LAUGHER") > 0),
    FULL_CREW("Full crew", "Win with all four classes.", "STEAL",
            (m, p) -> p.classesWon() == 4),
    VETERAN("Night-shift veteran", "Finish 25 matches.", "SPILL",
            (m, p) -> p.played() >= 25);

    private final String title;
    private final String description;
    private final String symbol;
    private final BiPredicate<MatchSummary, Profile> earned;

    Achievement(String title, String description, String symbol, BiPredicate<MatchSummary, Profile> earned) {
        this.title = title;
        this.description = description;
        this.symbol = symbol;
        this.earned = earned;
    }

    public String title() { return title; }
    public String description() { return description; }
    /** Name of the {@code game.gui.factory.Symbol} drawn beside it. */
    public String symbol() { return symbol; }
    boolean earned(MatchSummary match, Profile profile) { return earned.test(match, profile); }
}
