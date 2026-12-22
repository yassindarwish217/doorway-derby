package game.engine;

import game.engine.cards.ShieldCard;
import game.engine.dataloader.DataLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;

import static game.engine.Role.SCARER;
import static org.junit.jupiter.api.Assertions.*;

/** Bugs found by comparing what the game does with what its text says. */
class IdleShieldTest {
    private static final int LAUGHER_DOOR = 11;

    private static Game atDoor(Rules rules, int energy) throws Exception {
        Game game = new Game(SCARER, 4, rules);
        Player mover = game.getPlayer();
        mover.setPosition(LAUGHER_DOOR - mover.getMonster().distance(1, false, rules) - rules.extraSteps());
        mover.setEnergy(energy);
        mover.shielded = true;
        new Effects(rules, game.getBoard(), mover, game.getOpponent(), new ArrayList<>()).roll(1);
        assertEquals(LAUGHER_DOOR, mover.getPosition());
        return game;
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLASSIC", "STRATEGY", "QUICK"})
    void aShieldIsKeptWhenThereIsNoEnergyToLose(String mode) throws Exception {
        Game game = atDoor(Rules.named(mode), 0);
        assertTrue(game.getPlayer().isShielded(), "nothing was lost, so nothing was blocked");
        assertEquals(0, game.getPlayer().getEnergy());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLASSIC", "STRATEGY", "QUICK"})
    void aShieldStillBlocksARealLoss(String mode) throws Exception {
        Game game = atDoor(Rules.named(mode), 200);
        assertFalse(game.getPlayer().isShielded());
        assertEquals(200, game.getPlayer().getEnergy());
    }

    @Test void matchesFromTheFirstReleaseKeepTheirOldShield() throws Exception {
        assertFalse(atDoor(Rules.saved("CLASSIC", 1), 0).getPlayer().isShielded());
        assertFalse(atDoor(Rules.ORIGINAL, 0).getPlayer().isShielded());
    }

    @Test void revisionsNameTheRulesAMatchStartedWith() {
        for (Rules now : new Rules[]{Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK}) {
            assertEquals(Rules.REVISION, now.revision());
            assertSame(now, Rules.saved(now.name(), Rules.REVISION));
            Rules old = Rules.saved(now.name(), 1);
            assertEquals(1, old.revision());
            assertNotEquals(now, old);
        }
        assertThrows(IllegalArgumentException.class, () -> Rules.saved("CLASSIC", 0));
        assertThrows(IllegalArgumentException.class, () -> Rules.saved("CLASSIC", Rules.REVISION + 1));
    }

    /** Arriving with exactly the target is not enough for the team the finish door charges. */
    @Test void theFinishDoorTollIsAnnouncedBeforeArrival() throws Exception {
        Rules rules = Rules.CLASSIC;
        Game game = new Game(SCARER, 4, rules);
        Player scarer = game.getPlayer(), laugher = game.getOpponent();
        assertEquals(100, game.finishToll(scarer));
        assertEquals(0, game.finishToll(laugher), "the finish pays Laughers");
        scarer.shielded = true;
        assertEquals(0, game.finishToll(scarer));
        scarer.shielded = false;
        scarer.setPosition(Constants.WINNING_POSITION - 1);
        scarer.setEnergy(rules.winningEnergy() + 50);
        new Effects(rules, game.getBoard(), scarer, laugher, new ArrayList<>()).roll(1);
        assertEquals(rules.winningEnergy() - 50, scarer.getEnergy());
        assertFalse(scarer.hasWon());
        assertEquals(0, game.finishToll(scarer), "nothing more is due once there");
    }

    @Test void superShieldTextSaysItBreaksARivalShield() throws Exception {
        var card = DataLoader.readCards().stream().filter(c -> c instanceof ShieldCard).findFirst().orElseThrow();
        String text = card.getDescription();
        assertTrue(text.contains("break a rival shield"), text);
        Game game = new Game(SCARER, 4);
        game.getOpponent().shielded = true;
        card.performAction(new Effects(game.getRules(), game.getBoard(), game.getPlayer(), game.getOpponent(), new ArrayList<>()));
        assertTrue(game.getPlayer().isShielded());
        assertFalse(game.getOpponent().isShielded());
    }
}
