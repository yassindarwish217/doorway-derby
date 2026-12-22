package game.engine;

import game.ai.*;
import game.engine.cards.*;
import game.engine.monsters.MonsterClass;
import game.gui.controller.MatchOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;

import java.util.List;
import java.util.stream.Stream;

import static game.engine.Game.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class ModeTest {
    static Stream<Arguments> matches() {
        return Stream.of(Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK).flatMap(rules ->
                Stream.of(null, Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD)
                        .flatMap(level -> Stream.of(false, true).map(open -> Arguments.of(rules, level, open))));
    }

    @ParameterizedTest
    @MethodSource("matches")
    void completeRaceAndRestart(Rules rules, Difficulty level, boolean rivalOpens) throws Exception {
        var options = new MatchOptions(Role.LAUGHER, MonsterClass.SCHEMER, MonsterClass.DYNAMO,
                level, rivalOpens, rules, "Nour", "Omar");
        var data = Content.load();
        var game = new Game(data, options.setup(31));
        var cpu = level == null ? null : ComputerPlayer.create(level, 77, new Budget(12, 10, 0));
        var human = ComputerPlayer.create(Difficulty.MEDIUM, 12);
        var rival = rivalOpens ? game.getPlayer() : game.getOpponent();
        assertEquals(MonsterClass.DYNAMO, rival.getMonster().type());
        assertSame(rules, game.getRules());
        for (int i = 0; game.getWinner() == null && i < 1200; i++) {
            int turn = game.getTurnNumber();
            Player who = game.getCurrent();
            var decision = (who == rival && cpu != null ? cpu : human).prepare(game);
            var action = decision.decide();
            assertFalse(decision.fellBack());
            var command = game.command(action);
            var result = game.submit(command);
            assertTrue(result.accepted());
            assertTrue(game.getBoard().cardsRemaining() >= 0 && game.getBoard().cardsRemaining() <= 24);
            if (!rules.holdsCards()) assertNull(who.heldCard());
            if (action == POWER || action == PLAY_CARD || action == TRADE_CARD) {
                assertEquals(turn, game.getTurnNumber());
                assertSame(who, game.getCurrent());
                assertFalse(game.can(POWER));
                assertFalse(game.can(PLAY_CARD));
                if (action == POWER) {
                    var debit = result.events().get(0);
                    assertEquals(rules.powerupCost(), debit.before() - debit.after());
                }
            } else if (game.getChoice() == null && game.getWinner() == null) {
                assertEquals(turn + 1, game.getTurnNumber());
                assertNotSame(who, game.getCurrent());
            }
            assertFalse(game.submit(command).accepted());
        }
        assertNotNull(game.getWinner());
        assertTrue(game.getWinner().atFinish());
        assertTrue(game.getWinner().getEnergy() >= rules.winningEnergy());
        var rematch = new Game(data, options.setup(32));
        assertEquals(1, rematch.getTurnNumber());
        assertNull(rematch.getChoice());
        assertFalse(rematch.actionUsed());
        assertEquals(24, rematch.getBoard().cardsRemaining());
        for (var p : List.of(rematch.getPlayer(), rematch.getOpponent())) {
            assertEquals(0, p.getPosition());
            assertNull(p.heldCard());
            assertFalse(p.isFrozen() || p.isShielded() || p.isConfused());
        }
    }

    private Game strategy() throws Exception {
        return new Game(Role.SCARER, 16, Rules.STRATEGY);
    }

    @Test void tradeIsFlatAndExclusiveAndPublic() throws Exception {
        var game = strategy();
        Player p = game.getCurrent();
        assertEquals(Game.Rejection.NO_CARD, game.submit(game.command(PLAY_CARD)).rejection());
        p.held = new ShieldCard("Test", "", 1);
        p.setEnergy(600);
        var copy = game.planningCopy(23);
        assertSame(p.held, copy.getPlayer().heldCard());
        var trade = game.command(TRADE_CARD);
        assertTrue(game.submit(trade).accepted());
        assertNull(p.heldCard());
        assertEquals(680, p.getEnergy());
        assertFalse(game.submit(trade).accepted());
        assertFalse(game.can(POWER));
        assertTrue(game.can(ROLL));
        assertTrue(copy.submit(copy.command(PLAY_CARD)).accepted());
        assertTrue(copy.getCurrent().isShielded());
        assertFalse(p.isShielded());
        assertFalse(game.snapshot().restore().can(POWER));
    }

    @Test void shieldCountersTheftAndFrozenPlayerCannotUseCard() throws Exception {
        var g = strategy();
        Player actor = g.getCurrent(), other = g.getOpponent();
        actor.held = new EnergyStealCard("Steal", "", 1, 100);
        other.shielded = true;
        other.setEnergy(150);
        actor.setFrozen(true);
        assertFalse(g.can(PLAY_CARD) || g.can(TRADE_CARD));
        actor.setFrozen(false);
        var result = g.submit(g.command(PLAY_CARD));
        assertTrue(result.events().stream().anyMatch(e -> e.kind() == GameEvent.Kind.BLOCK));
        assertFalse(other.isShielded());
        assertEquals(150, other.getEnergy());
    }

    @Test void oneSlotRetainsFirstCardAndOverflowResolvesAcrossRefill() throws Exception {
        Content base = Content.load();
        Card shield = new ShieldCard("Guard", "Shield", 1);
        var g = new Game(new Content(base.cells(), List.of(shield), base.roster()),
                new Game.Setup(Role.SCARER, 3, Rules.STRATEGY));
        var events = new java.util.ArrayList<GameEvent>();
        var actor = g.getCurrent();
        var effects = new Effects(g.getRules(), g.getBoard(), actor, g.getOpponent(), events);
        effects.advance(4);
        assertSame(shield, actor.heldCard());
        assertFalse(actor.isShielded());
        assertEquals(0, g.getBoard().cardsRemaining());
        actor.setPosition(0);
        effects.advance(4);
        assertSame(shield, actor.heldCard());
        assertTrue(actor.isShielded());
        assertEquals(1, events.stream().filter(e -> e.kind() == GameEvent.Kind.RESHUFFLE).count());
    }

    @Test void quickAddsTwoStepsForEachClassAndKeepsTheRealFinish() throws Exception {
        for (var type : MonsterClass.values()) {
            var game = new Game(Content.load(), new Game.Setup(Role.SCARER, 0, Rules.QUICK, type, null));
            var p = game.getPlayer();
            var effects = new Effects(Rules.QUICK, game.getBoard(), p, game.getOpponent(), new java.util.ArrayList<>());
            for (int die = 1; die <= 6; die++)
                assertEquals(2 + p.getMonster().distance(die, false, Rules.QUICK), effects.distance(die));
            p.setPosition(99);
            p.setEnergy(1099);
            assertNull(game.getWinner());
            game.playTurn();
            assertSame(p, game.getWinner());
        }
    }

    @Test void rejectsAmbiguousNames() {
        assertThrows(IllegalArgumentException.class, () -> new MatchOptions(Role.LAUGHER, null, null, null,
                false, Rules.CLASSIC, "Sam", " sam "));
    }

    @Test void whoeverGoesSecondInQuickMatchStartsWithExtraEnergy() throws Exception {
        for (Rules rules : new Rules[]{Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK}) {
            Game game = new Game(Role.SCARER, 5, rules);
            int extra = rules == Rules.QUICK ? 125 : 0;
            assertEquals(extra, rules.secondSeatEnergy());
            assertEquals(game.getPlayer().getMonster().getEnergy(), game.getPlayer().getEnergy());
            assertEquals(game.getOpponent().getMonster().getEnergy() + extra, game.getOpponent().getEnergy());
            assertEquals(0, Rules.saved(rules.name(), 1).secondSeatEnergy(), "matches saved by 1.0.0 had no bonus");
        }
    }
}
