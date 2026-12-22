package game.engine;

import game.engine.cards.Card;
import game.engine.cards.StartOverCard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

/** Goal 10: every validation rule of a ruleset, and the mode definitions built on Classic. */
class RulesValidationTest {
    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"name,' '", "winningEnergy,0", "powerupCost,0", "slipPenalty,-1", "startingEnergy,-2",
            "opposingDoorPenaltyPercent,-1", "finishRecharge,-1", "resetSetback,-1", "dynamoGainPercent,99",
            "multitaskerGainBonus,-1", "schemerGainBonus,-1", "schemerSteal,-1", "schemerStationSteal,-1",
            "dasherBoostDuration,-1", "multitaskerBoostDuration,-1", "cardTrade,-1", "extraSteps,-1",
            "extraSteps,100", "winningEnergy,abc"})
    void rejectsEveryInvalidValue(String component, String value) {
        assertThrows(IllegalArgumentException.class, () -> Rules.CLASSIC.with(component, value));
    }

    @Test void nullMoveTablesAreRejected() {
        var c = Rules.CLASSIC;
        assertThrows(IllegalArgumentException.class, () -> new Rules("X", 1, 1, 0, -1, 0, 0, false, 0, 100, 0, null, 0,
                0, 0, 0, c.dasherMoves(), c.dasherBoostMoves(), 0, 0, 0, false));
    }

    /**
     * The Goal 10 Classic Dasher retune must not leak into the other modes: Strategy and Quick keep the
     * Dasher numbers they were measured with in Goal 08, and the guided match keeps its scripted race.
     */
    @Test void modesKeepTheirMeasuredDasher() {
        assertEquals("1/2/3/5/6/7", Rules.STRATEGY.dasherMoves().toString());
        assertEquals("2/3/5/6/8/9", Rules.QUICK.dasherMoves().toString());
        assertEquals(4, Rules.STRATEGY.dasherBoostDuration());
        assertEquals(4, Rules.QUICK.dasherBoostDuration());
        assertEquals(Rules.QUICK.dasherMoves(), Rules.TUTORIAL.dasherMoves());
        assertEquals(Rules.QUICK.dasherBoostDuration(), Rules.TUTORIAL.dasherBoostDuration());
        var quick = Rules.QUICK.values();
        var classic = Rules.CLASSIC.values();
        var changed = quick.keySet().stream().filter(k -> !quick.get(k).equals(classic.get(k))).toList();
        assertEquals(java.util.List.of("name", "winningEnergy", "resetSetback", "dasherMoves", "dasherBoostDuration",
                "extraSteps"), changed);
        assertTrue(Rules.STRATEGY.holdsCards());
        assertFalse(Rules.QUICK.holdsCards());
        assertEquals("Quick Match", Rules.QUICK.title());
        assertEquals("Guided match", Rules.TUTORIAL.title());
        assertEquals("CUSTOM", Rules.CLASSIC.renamed("CUSTOM").title());
    }

    @Test void resetTextFollowsTheModeSetback() throws Exception {
        for (Card card : Content.load().cards()) {
            if (!(card instanceof StartOverCard)) continue;
            assertEquals(card.getDescription(), Rules.CLASSIC.description(card));
            assertTrue(Rules.QUICK.description(card).endsWith("back 12 cells"));
            assertTrue(Rules.ORIGINAL.description(card).endsWith("back to start"));
        }
    }
}
