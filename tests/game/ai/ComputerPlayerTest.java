package game.ai;

import game.engine.*;
import game.engine.monsters.MonsterClass;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static game.engine.Game.Action.*;
import static org.junit.jupiter.api.Assertions.*;

/** Goal 04 computer players: legality, fairness, tactics, determinism and cancellation. */
class ComputerPlayerTest {
    private static final Rules CLASSIC = Rules.CLASSIC;
    /** Small deterministic budget so the tactical tests stay fast. */
    private static final Budget QUICK = new Budget(64, 120, 0);

    private static Content content;

    private static Content content() throws Exception {
        if (content == null) content = Content.load();
        return content;
    }

    private static Game game(MonsterClass first, MonsterClass second, Role side, long seed) throws Exception {
        return new Game(content(), new Game.Setup(side, seed, CLASSIC, first, second));
    }

    private static Player rival(Game g) { return g.getCurrent() == g.getPlayer() ? g.getOpponent() : g.getPlayer(); }

    // ---- Legal play ---------------------------------------------------------------------------

    @ParameterizedTest @EnumSource(Difficulty.class)
    void everyDecisionIsLegalThroughWholeMatches(Difficulty level) throws Exception {
        Budget budget = level == Difficulty.HARD ? new Budget(12, 60, 0) : Budget.STANDARD;
        for (long seed = 1; seed <= (level == Difficulty.HARD ? 6 : 40); seed++) {
            Game g = new Game(content(), new Game.Setup(seed % 2 == 0 ? Role.SCARER : Role.LAUGHER, seed, CLASSIC));
            ComputerPlayer a = ComputerPlayer.create(level, seed, budget);
            ComputerPlayer b = ComputerPlayer.create(level, -seed, budget);
            while (g.getWinner() == null) {
                assertTrue(g.getTurnNumber() <= 1000, "match did not finish");
                Game.Action action = (g.getCurrent() == g.getPlayer() ? a : b).choose(g);
                Game.Result result = g.submit(g.command(action));
                assertTrue(result.accepted(), level + " chose " + action + ": " + result.rejection());
            }
        }
    }

    @ParameterizedTest @EnumSource(Difficulty.class)
    void onlyRollWhenNothingElseIsLegal(Difficulty level) throws Exception {
        Game g = game(MonsterClass.DYNAMO, MonsterClass.DASHER, Role.SCARER, 4);
        Fixtures.energy(g.getCurrent(), CLASSIC.powerupCost() - 1);
        assertEquals(ROLL, ComputerPlayer.create(level, 1, QUICK).choose(g));
        Fixtures.frozen(g.getCurrent(), true);
        assertEquals(ROLL, ComputerPlayer.create(level, 1, QUICK).choose(g));
    }

    @Test void finishedGameIsRefused() throws Exception {
        Game g = game(MonsterClass.DYNAMO, MonsterClass.DASHER, Role.SCARER, 2);
        Fixtures.place(g.getPlayer(), 99);
        Fixtures.energy(g.getPlayer(), CLASSIC.winningEnergy() - CLASSIC.finishRecharge());
        g.playTurn();
        assertNotNull(g.getWinner());
        assertThrows(IllegalStateException.class, () -> ComputerPlayer.create(Difficulty.HARD, 1).prepare(g));
    }

    // ---- Immediate wins, threats, saving versus spending ------------------------------------------

    /** A game whose pending choice is: MOVE onto 99 with enough energy to win, or BRAKE on 98. */
    private static Game winningChoice() throws Exception {
        for (long seed = 0; seed < 400; seed++) {
            Game g = game(MonsterClass.DYNAMO, MonsterClass.MULTITASKER, Role.SCARER, seed);
            int die = Fixtures.nextDie(g);
            if (die < 2) continue;
            Fixtures.activate(g, 99);   // a spent door on 99: arriving changes no energy
            Fixtures.place(g.getPlayer(), 99 - die);
            Fixtures.energy(g.getPlayer(), CLASSIC.winningEnergy());
            g.submit(g.command(ROLL));
            if (g.getChoice() != null && g.getChoice().moveDestination() == 99) return g;
        }
        throw new AssertionError("no seed");
    }

    @Test void mediumAndHardTakeAnImmediateWin() throws Exception {
        Game g = winningChoice();
        assertEquals(MOVE, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
        assertEquals(MOVE, ComputerPlayer.create(Difficulty.HARD, 1, QUICK).choose(g));
        Game.Result r = g.submit(g.command(MOVE));
        assertSame(g.getPlayer(), g.getWinner(), r.events().toString());
    }

    /** The current player is a Dynamo far from home; the rival waits on 99 and wins with its next recharge. */
    private static Game rivalAboutToWin(MonsterClass me) throws Exception {
        Game g = game(me, MonsterClass.MULTITASKER, Role.SCARER, 6);
        Fixtures.place(g.getPlayer(), 40);
        Fixtures.energy(g.getPlayer(), 900);
        Fixtures.place(g.getOpponent(), 99);
        Fixtures.energy(g.getOpponent(), CLASSIC.winningEnergy() - 100);
        return g;
    }

    @Test void dynamoFreezesARivalWhoWinsNextTurn() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.DYNAMO);
        assertEquals(POWER, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
        assertEquals(POWER, ComputerPlayer.create(Difficulty.HARD, 1, QUICK).choose(g));
        // Without the threat, freezing a distant rival is not worth 350 energy.
        Fixtures.place(g.getOpponent(), 45);
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
    }

    @Test void schemerStealsWhenTheftDelaysTheWin() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.SCHEMER);
        assertEquals(POWER, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
        assertEquals(POWER, ComputerPlayer.create(Difficulty.HARD, 1, QUICK).choose(g));
        // A shield blocks the theft, so the power cannot stop the win: keep the energy.
        Fixtures.shielded(g.getOpponent(), true);
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
    }

    @Test void neverSpendsTheEnergyThatWinsThisTurn() throws Exception {
        Game g = game(MonsterClass.DYNAMO, MonsterClass.MULTITASKER, Role.SCARER, 8);
        Fixtures.place(g.getPlayer(), 99);
        Fixtures.energy(g.getPlayer(), CLASSIC.winningEnergy() - CLASSIC.finishRecharge());
        Fixtures.place(g.getOpponent(), 97);
        Fixtures.energy(g.getOpponent(), 5000);   // even a rival threat does not justify losing the win
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.HARD, 1, QUICK).choose(g));
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.EASY, 1).choose(g));
        g.submit(g.command(ROLL));
        assertSame(g.getPlayer(), g.getWinner());
    }

    @Test void mediumSavesWhenAPowerWouldOnlyCostRechargeTurns() throws Exception {
        Game g = game(MonsterClass.MULTITASKER, MonsterClass.DYNAMO, Role.SCARER, 9);
        // Near the finish with few doors left, every 350 spent is more than two extra recharge turns.
        Fixtures.place(g.getPlayer(), 85);
        Fixtures.energy(g.getPlayer(), 700);
        Fixtures.place(g.getOpponent(), 80);
        Fixtures.energy(g.getOpponent(), 700);
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.MEDIUM, 1).choose(g));
        assertEquals(ROLL, ComputerPlayer.create(Difficulty.HARD, 1, QUICK).choose(g));
    }

    @Test void easyBuysOnlyWithAClearSurplus() throws Exception {
        Game g = game(MonsterClass.DASHER, MonsterClass.DYNAMO, Role.LAUGHER, 9);
        Fixtures.energy(g.getPlayer(), CLASSIC.winningEnergy() + CLASSIC.powerupCost());
        assertEquals(POWER, ComputerPlayer.create(Difficulty.EASY, 1).choose(g));
        Fixtures.energy(g.getPlayer(), CLASSIC.powerupCost());
        ComputerPlayer easy = ComputerPlayer.create(Difficulty.EASY, 3);
        for (int i = 0; i < 400; i++) assertEquals(ROLL, easy.choose(g));
    }

    // ---- Uncertainty ---------------------------------------------------------------------------

    @Test void finishChanceCountsTheFacesThatReachTheGoal() throws Exception {
        Game g = game(MonsterClass.DYNAMO, MonsterClass.MULTITASKER, Role.SCARER, 1);
        Fixtures.activate(g, 99);
        Fixtures.energy(g.getPlayer(), CLASSIC.winningEnergy());
        Evaluation eval = new Evaluation(g);
        for (int cells = 1; cells <= 7; cells++) {
            Fixtures.place(g.getPlayer(), 99 - cells);
            double expected = Math.max(0, 7 - cells) / 6.0;
            assertEquals(expected, eval.winsNextTurn(Evaluation.Side.of(g.getPlayer())), 1e-9, "cells " + cells);
        }
        Fixtures.energy(g.getPlayer(), CLASSIC.winningEnergy() - 1);
        assertEquals(0, eval.winsNextTurn(Evaluation.Side.of(g.getPlayer())));
    }

    @Test void cardCellIsValuedAsTheRarityWeightedAverage() throws Exception {
        Game g = game(MonsterClass.DYNAMO, MonsterClass.MULTITASKER, Role.SCARER, 1);
        Fixtures.place(g.getPlayer(), 10);
        Fixtures.place(g.getOpponent(), 30);
        Evaluation eval = new Evaluation(g);
        List<Integer> route = List.of(12);   // card cell
        Evaluation.Side me = Evaluation.Side.of(g.getPlayer()).at(12), rival = Evaluation.Side.of(g.getOpponent());
        double sum = 0;
        var deck = g.getBoard().getCardDistribution();
        for (var card : deck) {
            Evaluation.Side[] after = eval.card(card, me, rival);
            sum += eval.advantage(after[0], after[1], -1);
        }
        assertEquals(sum / deck.size(), eval.routeValue(route), 1e-9);
        // Behind the rival, a swap card is likely: the card cell beats a plain cell of the same distance.
        assertTrue(eval.routeValue(route) > eval.routeValue(List.of(14)) - 0.5);
    }

    @Test void hardSearchesEveryRealDecisionWithItsFullBudget() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.MULTITASKER);
        Decision d = ComputerPlayer.create(Difficulty.HARD, 5, QUICK).prepare(g);
        d.decide();
        assertEquals(QUICK.samples(), d.samples());
        assertFalse(d.fellBack());
    }

    // ---- Fairness: hidden information ----------------------------------------------------------

    /** States from real matches, including pending choices and purchase decisions. */
    private static List<Game> positions() throws Exception {
        List<Game> found = new ArrayList<>();
        for (long seed = 1; seed <= 6; seed++) {
            Game g = new Game(content(), new Game.Setup(Role.SCARER, seed, CLASSIC));
            ComputerPlayer medium = ComputerPlayer.create(Difficulty.MEDIUM, seed);
            while (g.getWinner() == null && found.size() < seed * 12) {
                if (g.getChoice() != null || g.can(POWER)) found.add(g.snapshot().restore());
                g.submit(g.command(medium.choose(g)));
            }
        }
        return found;
    }

    @ParameterizedTest @EnumSource(Difficulty.class)
    void changingOnlyHiddenInformationNeverChangesADecision(Difficulty level) throws Exception {
        Budget budget = level == Difficulty.HARD ? new Budget(24, 60, 0) : Budget.STANDARD;
        int compared = 0;
        for (Game position : positions()) {
            for (long hidden = 1; hidden <= 2; hidden++) {
                // Same visible state, different future dice, deck order and seed.
                Game other = position.planningCopy(hidden * 7919);
                ComputerPlayer a = ComputerPlayer.create(level, 42, budget), b = ComputerPlayer.create(level, 42, budget);
                assertEquals(a.choose(position), b.choose(other), level + " at turn " + position.getTurnNumber());
                compared++;
            }
        }
        assertTrue(compared >= 60, "compared " + compared);
    }

    @Test void thinkingNeverConsumesTheLiveDiceOrDeck() throws Exception {
        for (Game position : positions().subList(0, 10)) {
            Game reference = position.snapshot().restore();
            ComputerPlayer.create(Difficulty.HARD, 1, QUICK).choose(position);
            for (int i = 0; i < 30 && position.getWinner() == null; i++) {
                Game.Action a = position.getChoice() != null ? MOVE : ROLL;
                assertEquals(reference.submit(reference.command(a)).events(), position.submit(position.command(a)).events());
            }
        }
    }

    // ---- Determinism and cancellation -----------------------------------------------------------

    @ParameterizedTest @EnumSource(Difficulty.class)
    void sameSeedSameDecisions(Difficulty level) throws Exception {
        Budget budget = level == Difficulty.HARD ? new Budget(16, 60, 0) : Budget.STANDARD;
        List<Game.Action> first = new ArrayList<>(), second = new ArrayList<>();
        for (List<Game.Action> trace : List.of(first, second)) {
            Game g = new Game(content(), new Game.Setup(Role.LAUGHER, 12, CLASSIC));
            ComputerPlayer p = ComputerPlayer.create(level, 99, budget), q = ComputerPlayer.create(Difficulty.EASY, 98);
            while (g.getWinner() == null) {
                Game.Action a = (g.getCurrent() == g.getPlayer() ? p : q).choose(g);
                trace.add(a);
                g.submit(g.command(a));
            }
        }
        assertEquals(first, second);
    }

    @Test void hardWithTooFewSamplesPlaysExactlyLikeMedium() throws Exception {
        Game g = new Game(content(), new Game.Setup(Role.SCARER, 21, CLASSIC));
        ComputerPlayer hard = ComputerPlayer.create(Difficulty.HARD, 3, new Budget(HardPlayer.MIN_SAMPLES - 1, 60, 0));
        while (g.getWinner() == null) {
            Game.Action expected = MediumPlayer.policy(g);
            assertEquals(expected, hard.choose(g));
            g.submit(g.command(expected));
        }
    }

    @Test void cancelledBeforeStartAnswersWithTheMediumChoice() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.DYNAMO);
        Decision d = ComputerPlayer.create(Difficulty.HARD, 1).prepare(g);
        d.cancel();
        assertEquals(MediumPlayer.policy(g), d.decide());
        assertEquals(0, d.samples());
        assertTrue(d.isCancelled() && d.fellBack());
    }

    @Test void cancellingFromAnotherThreadStopsARunningSearch() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.MULTITASKER);
        Decision d = ComputerPlayer.create(Difficulty.HARD, 1, new Budget(10_000_000, 200, 0)).prepare(g);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<Game.Action> answer = worker.submit(d::decide);
            Thread.sleep(100);
            d.cancel();
            Game.Action action = answer.get(5, TimeUnit.SECONDS);
            assertTrue(g.can(action));
            assertTrue(d.samples() > 0 && d.samples() < 10_000_000 && d.fellBack());
        } finally {
            worker.shutdownNow();
        }
    }

    @Test void timeLimitBoundsLatencyWithALegalAnswer() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.MULTITASKER);
        Decision d = ComputerPlayer.create(Difficulty.HARD, 1, new Budget(10_000_000, 200, 100)).prepare(g);
        long start = System.nanoTime();
        Game.Action action = d.decide();
        assertTrue((System.nanoTime() - start) / 1e6 < 2_000, "took " + (System.nanoTime() - start) / 1e6 + " ms");
        assertTrue(g.can(action));
    }

    @Test void preparedDecisionIgnoresLaterChangesToTheLiveGame() throws Exception {
        Game g = rivalAboutToWin(MonsterClass.DYNAMO);
        Decision d = ComputerPlayer.create(Difficulty.MEDIUM, 1).prepare(g);
        Fixtures.place(g.getOpponent(), 10);   // after preparing, the live threat disappears
        assertEquals(POWER, d.decide());
    }

    @Test void fallbackIsAlwaysLegal() throws Exception {
        Game choice = winningChoice();
        assertTrue(choice.can(Decision.fallback(choice)));
        Game plain = game(MonsterClass.DYNAMO, MonsterClass.DASHER, Role.SCARER, 3);
        assertTrue(plain.can(Decision.fallback(plain)));
    }

    // ---- Strength (small sample; full measurements are in docs/ai) ---------------------------

    @Test void mediumBeatsEasyOverPairedSeats() throws Exception {
        int mediumWins = 0, finished = 0;
        for (long seed = 3_000_001; seed <= 3_000_150; seed++) {
            for (int mediumSeat = 1; mediumSeat <= 2; mediumSeat++) {
                Game g = new Game(content(), new Game.Setup(Role.SCARER, seed, CLASSIC));
                ComputerPlayer medium = ComputerPlayer.create(Difficulty.MEDIUM, seed);
                ComputerPlayer easy = ComputerPlayer.create(Difficulty.EASY, seed);
                Player mediumPlayer = mediumSeat == 1 ? g.getPlayer() : g.getOpponent();
                while (g.getWinner() == null && g.getTurnNumber() <= 1000)
                    g.submit(g.command((g.getCurrent() == mediumPlayer ? medium : easy).choose(g)));
                if (g.getWinner() == null) continue;
                finished++;
                if (g.getWinner() == mediumPlayer) mediumWins++;
            }
        }
        assertEquals(300, finished);
        assertTrue(mediumWins > 0.55 * finished, "Medium won " + mediumWins + " of " + finished);
    }
}
