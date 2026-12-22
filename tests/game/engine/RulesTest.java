package game.engine;

import game.engine.cards.Card;
import game.engine.cards.StartOverCard;
import game.engine.dataloader.DataLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RulesTest {
    @Test void originalKeepsGoalTwoNumbers() {
        Rules r = Rules.ORIGINAL;
        assertEquals(1000, r.winningEnergy());
        assertEquals(500, r.powerupCost());
        assertEquals(0, r.finishRecharge());
        assertFalse(r.brakeChoice());
        assertEquals(0, r.resetSetback());
        assertEquals(List.of(2, 4, 6, 8, 10, 12), r.dasherMoves().cells());
        assertEquals(List.of(0, 1, 1, 2, 2, 3), r.multitaskerMoves().cells());
        assertEquals(200, r.dynamoGainPercent());
        assertEquals(200, r.multitaskerGainBonus());
        assertEquals(10, r.schemerSteal());
    }

    @Test void classicDiffersOnlyInDocumentedRules() {
        Map<String, Object> before = Rules.ORIGINAL.values(), after = Rules.CLASSIC.values();
        var changed = before.keySet().stream().filter(k -> !before.get(k).equals(after.get(k))).toList();
        assertEquals(List.of("name", "winningEnergy", "powerupCost", "finishRecharge", "brakeChoice", "resetSetback",
                "dynamoGainPercent", "multitaskerGainBonus", "multitaskerMoves", "schemerGainBonus", "schemerSteal",
                "schemerStationSteal", "dasherMoves", "keepIdleShield"), changed);
        assertTrue(Rules.CLASSIC.schemerSteal() < Rules.CLASSIC.finishRecharge(),
                "theft at or above the recharge can hold a waiting rival forever");
        assertSame(Rules.CLASSIC, Rules.named("classic"));
        assertThrows(IllegalArgumentException.class, () -> Rules.named("other"));
    }

    @Test void variantsParseEveryComponentTypeAndValidate() {
        Rules r = Rules.CLASSIC.with("winningEnergy", "900").with("brakeChoice", "false")
                .with("dasherMoves", "1/2/3/4/5/6").renamed("TEST");
        assertEquals(900, r.winningEnergy());
        assertFalse(r.brakeChoice());
        assertEquals(6, r.dasherMoves().forDie(6));
        assertEquals("TEST", r.name());
        assertEquals("1/2/3/4/5/6", r.values().get("dasherMoves"));
        assertEquals(1800, Rules.CLASSIC.winningEnergy(), "variants never modify the original");
        assertThrows(IllegalArgumentException.class, () -> r.with("missing", "1"));
        assertThrows(IllegalArgumentException.class, () -> r.with("winningEnergy", "0"));
        assertThrows(IllegalArgumentException.class, () -> r.with("brakeChoice", "maybe"));
        assertThrows(IllegalArgumentException.class, () -> r.with("finishRecharge", "-5"));
        assertThrows(IllegalArgumentException.class, () -> r.with("dynamoGainPercent", "50"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1/2/3", "1/2/3/4/5/6/7", "1/2/3/4/5/-1", "1/2/3/4/5/100", "a/b/c/d/e/f"})
    void moveTablesNeedSixBoardDistances(String table) {
        assertThrows(IllegalArgumentException.class, () -> Moves.parse(table));
    }

    @Test void moveTableLooksUpEachFace() {
        Moves m = Moves.parse("2, 3, 5, 6, 8, 9");
        assertEquals(5.5, m.mean());
        assertEquals(2, m.forDie(1));
        assertEquals(9, m.forDie(6));
        assertThrows(IllegalArgumentException.class, () -> m.forDie(0));
        assertThrows(IllegalArgumentException.class, () -> m.forDie(7));
        assertEquals("2/3/5/6/8/9", m.toString());
    }

    @Test void resetCardTextMatchesClassicSetback() throws Exception {
        for (Card card : DataLoader.readCards())
            if (card instanceof StartOverCard)
                assertTrue(card.getDescription().contains("back " + Rules.CLASSIC.resetSetback() + " cells"),
                        card.getName() + " describes the Classic rule");
    }
}
