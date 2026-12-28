package game.ai;

import game.engine.*;
import game.engine.Game.Action;
import game.engine.Game.Spot;
import game.engine.monsters.MonsterClass;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoachTest {
    /** Rolls until the learner on this cell has a choice. */
    private static Game choice(int cell, int energy, int move) throws Exception { return choice(new Spot(cell, energy), move); }

    private static Game choice(Spot start, int move) throws Exception {
        for (long seed = 0; seed < 200; seed++) {
            Game game = Game.prepared(Content.load(), new Game.Setup(Role.SCARER, seed, Rules.CLASSIC, MonsterClass.DYNAMO,
                    MonsterClass.DASHER), start, new Spot(8, 100), List.of());
            game.submit(game.command(Action.ROLL));
            if (game.getChoice() != null && game.getChoice().moveRoute().get(0) == move) return game;
        }
        throw new AssertionError("no roll to " + move);
    }

    @Test void aHintNamesBothStopsAndTheBetterOne() throws Exception {
        assertEquals("Try Move: cell 65 pays you 150.\nBrake: cell 64 is empty.", Coach.hint(choice(62, 300, 65)));
        assertEquals("Try Brake: cell 70 is empty.\nMove: cell 71 costs you 90.", Coach.hint(choice(68, 300, 71)));
        assertTrue(Coach.hint(choice(38, 300, 42)).contains("the sign on 42 sends you back to 30"));
        assertTrue(Coach.hint(choice(46, 300, 52)).contains("the belt on 52 goes to 62"));
    }

    @Test void nothingIsLostAtZeroEnergy() throws Exception {
        assertTrue(Coach.hint(choice(68, 0, 71)).contains("cell 71 costs you nothing"));
        assertTrue(Coach.hint(choice(new Spot(68, 0, true, 0), 71)).contains("cell 71 costs you nothing"), "the shield stays when there is nothing to lose");
    }

    @Test void onlyACostlyMoveIsMentioned() throws Exception {
        Game sign = choice(38, 300, 42);
        assertTrue(Coach.costly(sign, Action.MOVE).startsWith("That was costly: the sign on 42 sends you back to 30.\nBrake was better:"));
        assertNull(Coach.costly(sign, Action.BRAKE));
    }

    @Test void powersAreJudgedByWhatTheyLeave() throws Exception {
        Game close = Game.prepared(Content.load(), new Game.Setup(Role.SCARER, 2, Rules.CLASSIC, MonsterClass.DYNAMO,
                MonsterClass.DASHER), new Spot(95, 1950), new Spot(20, 400), List.of());
        assertEquals("Just roll.\nKeep your energy for cell 99.", Coach.hint(close));
        assertEquals(Action.ROLL, MediumPlayer.policy(close), "a clear leader does not pay away a win");
        assertTrue(Coach.costly(close, Action.POWER).startsWith("That power cost 350 energy."));
        Game threat = Game.prepared(Content.load(), new Game.Setup(Role.SCARER, 18, Rules.CLASSIC, MonsterClass.DYNAMO,
                MonsterClass.DASHER), new Spot(80, 2300), new Spot(97, 1900), List.of());
        assertTrue(Coach.hint(threat).startsWith("Use your power now"));
        assertTrue(Coach.costly(threat, Action.ROLL).startsWith("Your power would have helped"));
        assertNull(Coach.costly(threat, Action.POWER));
    }

    /** Over whole matches every hint is two short lines about a legal move, and reading it changes nothing. */
    @Test void hintsStayShortAndNeverTouchTheMatch() throws Exception {
        int costly = 0, decisions = 0;
        for (long seed = 0; seed < 40; seed++) {
            Game game = new Game(Content.load(), new Game.Setup(Role.SCARER, seed, Rules.QUICK, MonsterClass.DYNAMO, null));
            var easy = ComputerPlayer.create(Difficulty.EASY, seed);
            while (game.getWinner() == null && game.getTurnNumber() < 200) {
                String before = game.state().toString();
                String hint = Coach.hint(game);
                Action action = easy.choose(game);
                String costlyText = Coach.costly(game, action);
                assertEquals(before, game.state().toString());
                for (String text : costlyText == null ? List.of(hint) : List.of(hint, costlyText)) {
                    String[] rows = text.split("\n");
                    assertEquals(2, rows.length, text);
                    for (String row : rows) assertTrue(row.length() <= 80, row.length() + ": " + row);
                }
                decisions++;
                if (costlyText != null) costly++;
                game.submit(game.command(action));
            }
        }
        assertTrue(costly > 0 && costly < decisions / 5, costly + " of " + decisions + ": rare enough to matter");
    }
}
