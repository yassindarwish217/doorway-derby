package game.engine;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable ruleset for one match. Board layout stays in {@link Constants}; every number a balance
 * experiment may vary lives here, so two rulesets can be compared with the same engine code.
 * {@link #ORIGINAL} reproduces the corrected Goal 02 rules exactly and {@link #CLASSIC} is the tuned
 * default. {@link #with(String, String)} derives a variant for controlled experiments.
 *
 * @param winningEnergy        energy needed on cell 99 to win
 * @param powerupCost          price of one voluntary power (at most one per turn, before rolling)
 * @param slipPenalty          energy lost on each contamination sock
 * @param startingEnergy       starting energy for both players, or -1 for monsters.csv values
 * @param opposingDoorPenaltyPercent share of a fresh door's value lost by the other team's visitor
 * @param finishRecharge       energy an underfunded monster on cell 99 gains per turn instead of
 *                             rolling; 0 keeps the original lap through cell 0. When positive both
 *                             monsters may share cell 99
 * @param brakeChoice          after rolling, the mover may stop one cell short of the full move
 * @param resetSetback         cells a reset card sends a token back, or 0 for all the way to start
 * @param dynamoGainPercent    Dynamo door rewards as a percentage of face value
 * @param multitaskerGainBonus flat bonus on each MultiTasker door reward
 * @param multitaskerMoves     MultiTasker distance per die face
 * @param multitaskerBoostDuration moves at plain die speed after the MultiTasker's Focus power
 * @param schemerGainBonus     flat bonus on each Schemer door reward
 * @param schemerSteal         energy the Schemer's Chain Steal takes from the rival
 * @param schemerStationSteal  energy Chain Steal takes from each stationed monster
 * @param dasherMoves          Dasher distance per die face
 * @param dasherBoostMoves     Dasher distance per die face during Momentum Rush
 * @param dasherBoostDuration  moves that Momentum Rush lasts
 * @param keepIdleShield       a shield is kept when its owner has no energy to lose, as it always was for theft
 */
public record Rules(
        String name,
        int winningEnergy,
        int powerupCost,
        int slipPenalty,
        int startingEnergy,
        int opposingDoorPenaltyPercent,
        int finishRecharge,
        boolean brakeChoice,
        int resetSetback,
        int dynamoGainPercent,
        int multitaskerGainBonus,
        Moves multitaskerMoves,
        int multitaskerBoostDuration,
        int schemerGainBonus,
        int schemerSteal,
        int schemerStationSteal,
        Moves dasherMoves,
        Moves dasherBoostMoves,
        int dasherBoostDuration,
        int extraSteps,
        int cardTrade,
        boolean keepIdleShield) {

    /** Goal 02 behavior: 1,000 energy to win, 500 per power, original class numbers, laps at 99. */
    public static final Rules ORIGINAL = new Rules("ORIGINAL", 1000, 500, 100, -1, 100, 0, false, 0,
            200, 200, Moves.of(0, 1, 1, 2, 2, 3), 2, 10, 10, 10,
            Moves.of(2, 4, 6, 8, 10, 12), Moves.of(3, 6, 9, 12, 15, 18), 3, 0, 0, false);

    /**
     * Goal 03 tuned default used by the desktop game. Selected on training seeds 1-300 and checked on
     * fresh seeds; see docs/balance/README.md for the evidence behind each number. Goal 10 slowed the
     * Dasher after the computer levels showed it winning 62% of Medium self-play; see docs/quality.
     */
    public static final Rules CLASSIC = new Rules("CLASSIC",
            1800,   // winningEnergy: energy is no longer a stalled bottleneck, so the target rises
            350,    // powerupCost
            100,    // slipPenalty (unchanged)
            -1,     // startingEnergy: monsters.csv values (unchanged)
            100,    // opposingDoorPenaltyPercent (unchanged)
            150,    // finishRecharge: guarantees a natural ending without laps over spent doors
            true,   // brakeChoice: the shared tactical decision every turn
            30,     // resetSetback: reset cards cost about a third of the board, not all of it
            150,    // dynamoGainPercent: x1.5 instead of x2
            175,    // multitaskerGainBonus
            Moves.of(1, 2, 3, 3, 4, 5), 2,     // MultiTasker: steady, Focus restores the plain die
            30,     // schemerGainBonus
            125,    // schemerSteal: kept below finishRecharge so theft cannot freeze an ending
            15,     // schemerStationSteal
            Moves.of(2, 3, 4, 5, 6, 7),        // Dasher: the die plus one (Goal 10; was 2/3/5/6/8/9)
            Moves.of(3, 6, 9, 12, 15, 18), 3, 0, 0, true); // Momentum Rush: triple speed for three moves (Goal 10; was four)

    /** Strategy and Quick keep the Dasher numbers they were measured and tuned with in Goal 08. */
    public static final Rules STRATEGY = CLASSIC.renamed("STRATEGY").with("cardTrade", "80")
            .with("dasherMoves", "1/2/3/5/6/7").with("dasherBoostDuration", "4");
    public static final Rules QUICK = CLASSIC.renamed("QUICK").with("winningEnergy", "1100")
            .with("extraSteps", "2").with("resetSetback", "12")
            .with("dasherMoves", "2/3/5/6/8/9").with("dasherBoostDuration", "4");
    /** The guided first match: Quick Match pace with a lower target, so a lesson ends in a real win. */
    public static final Rules TUTORIAL = QUICK.renamed("TUTORIAL").with("winningEnergy", "700");

    /**
     * Rules revision written into new saves. A save replays its commands, so a match started under older
     * numbers must keep them: revision 1 is every save made by version 1.0.0, which had no such entry.
     */
    public static final int REVISION = 2;

    /** The ruleset a save of the given revision was played with. */
    public static Rules saved(String name, int revision) {
        if (revision < 1 || revision > REVISION) throw new IllegalArgumentException("Unknown rules revision " + revision);
        Rules now = named(name);
        return revision == REVISION || now == ORIGINAL ? now : now.with("keepIdleShield", "false");
    }

    /** The revision to store with a match on these rules. */
    public int revision() { return equals(named(name)) ? REVISION : 1; }

    public boolean holdsCards() { return cardTrade > 0; }

    public String description(game.engine.cards.Card card) {
        if (card instanceof game.engine.cards.StartOverCard && resetSetback != 30)
            return (card.isLucky() ? "Send your rival " : "Move ") + (resetSetback == 0 ? "back to start"
                    : "back " + resetSetback + " cells");
        return card.getDescription();
    }

    public String title() {
        return switch (name) {
            case "CLASSIC" -> "Classic";
            case "QUICK" -> "Quick Match";
            case "STRATEGY" -> "Strategy";
            case "TUTORIAL" -> "Guided match";
            default -> name;
        };
    }

    public Rules {
        if (cardTrade < 0 || extraSteps < 0 || extraSteps > 99) throw new IllegalArgumentException("Bad mode rule");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Ruleset needs a name");
        if (winningEnergy < 1 || powerupCost < 1 || slipPenalty < 0) throw new IllegalArgumentException("Bad energy rule");
        if (startingEnergy < -1 || opposingDoorPenaltyPercent < 0 || finishRecharge < 0 || resetSetback < 0)
            throw new IllegalArgumentException("Bad board rule");
        if (dynamoGainPercent < 100 || multitaskerGainBonus < 0
                || schemerGainBonus < 0 || schemerSteal < 0 || schemerStationSteal < 0)
            throw new IllegalArgumentException("Bad class bonus");
        if (multitaskerMoves == null || dasherMoves == null || dasherBoostMoves == null
                || dasherBoostDuration < 0 || multitaskerBoostDuration < 0)
            throw new IllegalArgumentException("Bad movement rule");
    }

    public static Rules named(String name) {
        switch (name.toUpperCase()) {
            case "ORIGINAL": return ORIGINAL;
            case "CLASSIC": return CLASSIC;
            case "STRATEGY": return STRATEGY;
            case "QUICK": return QUICK;
            default: throw new IllegalArgumentException("Unknown ruleset " + name + " (ORIGINAL, CLASSIC, STRATEGY or QUICK)");
        }
    }

    public Rules renamed(String newName) { return with("name", newName); }

    /** Copy with one component replaced, parsed from text. Used by experiment configuration. */
    public Rules with(String component, String value) {
        RecordComponent[] parts = Rules.class.getRecordComponents();
        Object[] args = new Object[parts.length];
        boolean found = false;
        try {
            for (int i = 0; i < parts.length; i++) {
                args[i] = parts[i].getAccessor().invoke(this);
                if (!parts[i].getName().equals(component)) continue;
                found = true;
                Class<?> type = parts[i].getType();
                if (type == int.class) args[i] = Integer.parseInt(value.strip());
                else if (type == boolean.class) args[i] = parseBoolean(value);
                else if (type == Moves.class) args[i] = Moves.parse(value);
                else if (type.isEnum()) args[i] = enumValue(type, value);
                else args[i] = value;
            }
            if (!found) throw new IllegalArgumentException("Unknown rule " + component);
            Class<?>[] types = Arrays.stream(parts).map(RecordComponent::getType).toArray(Class<?>[]::new);
            return Rules.class.getDeclaredConstructor(types).newInstance(args);
        } catch (ReflectiveOperationException error) {
            Throwable cause = error.getCause();
            if (cause instanceof IllegalArgumentException) throw (IllegalArgumentException) cause;
            throw new IllegalStateException(error);
        }
    }

    private static boolean parseBoolean(String value) {
        if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false"))
            throw new IllegalArgumentException("Expected true or false: " + value);
        return Boolean.parseBoolean(value);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumValue(Class<?> type, String value) {
        return Enum.valueOf((Class) type, value.strip().toUpperCase());
    }

    /** Ordered component values, for reports and differences between rulesets. */
    public Map<String, Object> values() {
        Map<String, Object> values = new LinkedHashMap<>();
        try {
            for (RecordComponent part : Rules.class.getRecordComponents()) {
                Object value = part.getAccessor().invoke(this);
                values.put(part.getName(), value instanceof Moves ? value.toString() : value);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
        return values;
    }
}
