package game.engine;

import game.ai.Budget;
import game.ai.ComputerPlayer;
import game.ai.Difficulty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Goal 10: seeded invariants across every ruleset and computer level. A legal player is mixed with
 * random, stale and wrong-seat input; after every command the engine state must stay valid, and a
 * rejected command must leave the whole state, both random streams included, untouched.
 */
class InvariantTest {
    static Stream<Arguments> configurations() {
        return Stream.of(Rules.ORIGINAL, Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK)
                .flatMap(rules -> Stream.of(Difficulty.values()).flatMap(level ->
                        Stream.of(Role.values()).map(side -> Arguments.of(rules, level, side))));
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @MethodSource("configurations")
    void stateStaysValidAndRejectionsHaveNoEffect(Rules rules, Difficulty level, Role side) throws Exception {
        Content content = Content.load();
        SplittableRandom noise = new SplittableRandom(rules.name().hashCode() * 31L + level.ordinal() * 7 + side.ordinal());
        int matches = level == Difficulty.HARD ? 2 : 6;
        for (int m = 0; m < matches; m++) {
            Game game = new Game(content, new Game.Setup(side, 10_000L * level.ordinal() + m, rules));
            ComputerPlayer cpu = ComputerPlayer.create(level, m, new Budget(8, 12, 0));
            List<Integer> stations = game.getBoard().getStationedMonsters().stream().map(Player::getPosition).toList();
            int cap = rules == Rules.ORIGINAL ? 1500 : 900;
            int rejected = 0;
            for (int step = 0; step < 4 * cap && game.getWinner() == null; step++) {
                Map<String, String> before = game.state();
                int turn = game.getTurnNumber();
                Player mover = game.getCurrent();
                Game.Command command = noise.nextInt(5) == 0 ? noise(game, noise) : game.command(cpu.choose(game));
                Game.Rejection expected = game.rejection(command);
                Game.Result result = game.submit(command);
                assertEquals(expected, result.rejection());
                if (!result.accepted()) {
                    rejected++;
                    assertTrue(result.events().isEmpty());
                    assertEquals(before, game.state(), "rejected " + command.action() + " changed the match");
                    continue;
                }
                assertValid(game, stations);
                boolean passed = result.events().stream().anyMatch(e -> e.kind() == GameEvent.Kind.TURN);
                if (passed) {
                    assertEquals(turn + 1, game.getTurnNumber());
                    assertNotSame(mover, game.getCurrent());
                } else {
                    assertEquals(turn, game.getTurnNumber());
                    if (game.getWinner() == null) assertSame(mover, game.getCurrent());
                }
                if (game.getTurnNumber() > cap) break;
            }
            assertTrue(rejected > 0, "the noise produced no illegal input");
            if (rules != Rules.ORIGINAL) assertNotNull(game.getWinner(), rules.name() + " match did not finish");
            if (game.getWinner() != null) {
                Map<String, String> finished = game.state();
                for (Game.Action action : Game.Action.values()) {
                    Game.Result late = game.submit(game.command(action));
                    assertEquals(Game.Rejection.GAME_OVER, late.rejection());
                }
                assertEquals(finished, game.state());
                assertTrue(game.getWinner().hasWon());
                Player loser = game.getWinner() == game.getPlayer() ? game.getOpponent() : game.getPlayer();
                assertFalse(loser.hasWon(), "only one racer can win");
            }
        }
    }

    /** Random action, and sometimes a stale turn or the wrong seat. */
    private static Game.Command noise(Game game, SplittableRandom random) {
        Game.Action[] actions = Game.Action.values();
        Game.Action action = actions[random.nextInt(actions.length)];
        Player seat = game.getCurrent();
        int turn = game.getTurnNumber();
        switch (random.nextInt(4)) {
            case 0 -> turn += random.nextBoolean() ? 1 : -1;
            case 1 -> seat = seat == game.getPlayer() ? game.getOpponent() : game.getPlayer();
            default -> { }
        }
        return new Game.Command(seat, turn, action);
    }

    private static void assertValid(Game game, List<Integer> stations) {
        for (Player p : List.of(game.getPlayer(), game.getOpponent())) {
            assertTrue(p.getEnergy() >= 0, "negative energy");
            assertTrue(p.getPosition() >= 0 && p.getPosition() < Constants.BOARD_SIZE);
            assertTrue(p.getConfusionTurns() >= 0 && p.getSpeedTurns() >= 0);
            if (!game.getRules().holdsCards()) assertNull(p.heldCard(), "Classic rules never hold a card");
        }
        int a = game.getPlayer().getPosition(), b = game.getOpponent().getPosition();
        boolean shareable = a == Constants.STARTING_POSITION
                || a == Constants.WINNING_POSITION && game.getRules().finishRecharge() > 0;
        assertTrue(a != b || shareable, "two racers on cell " + a);
        assertEquals(stations, game.getBoard().getStationedMonsters().stream().map(Player::getPosition).toList());
        for (Player s : game.getBoard().getStationedMonsters()) assertTrue(s.getEnergy() >= 0);
        int deck = game.getBoard().cardsRemaining();
        assertTrue(deck >= 0 && deck <= game.getBoard().getCardDistribution().size());
        Game.Choice choice = game.getChoice();
        if (choice != null) assertNotEquals(choice.moveRoute(), choice.brakeRoute());
    }
}
