package game.ai;

import game.engine.Game;
import game.engine.Player;
import game.engine.monsters.MonsterClass;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Easy: rules a beginner can follow, with deliberate slips.
 *
 * <ul>
 *   <li>Move or brake: stop where the energy changes most in its favour right now (its own fresh door
 *       pays, the other team's door costs); the full move on a tie. One time in four it picks at random. With a Dasher, whose long moves are
 *       harder to judge, it is three times in four: this rule alone suited the Dasher far better than
 *       the other classes.</li>
 *   <li>Power: only with a clear surplus (enough to win left after paying).</li>
 * </ul>
 * It never looks at the rival or ahead, so it misses threats and plans nothing.
 */
final class EasyPlayer extends ComputerPlayer {
    static final double SLIP = 0.25;
    static final double DASHER_SLIP = 0.75;

    EasyPlayer(long seed, Budget budget) { super(Difficulty.EASY, seed, budget); }

    @Override
    Game.Action decide(Game view, SplittableRandom random, Decision control) {
        Game.Choice choice = view.getChoice();
        if (choice != null) {
            boolean dasher = view.getCurrent().getMonster().type() == MonsterClass.DASHER;
            if (random.nextDouble() < (dasher ? DASHER_SLIP : SLIP)) return random.nextBoolean() ? Game.Action.MOVE : Game.Action.BRAKE;
            return energyAt(view, choice.brakeRoute()) > energyAt(view, choice.moveRoute())
                    ? Game.Action.BRAKE : Game.Action.MOVE;
        }
        if (view.can(Game.Action.PLAY_CARD) && random.nextDouble() > SLIP)
            return view.getCurrent().heldCard().isLucky() ? Game.Action.PLAY_CARD : Game.Action.TRADE_CARD;
        if (!view.can(Game.Action.POWER)) return Game.Action.ROLL;
        Player me = view.getCurrent();
        return me.getEnergy() >= view.getRules().powerupCost() + view.getRules().winningEnergy()
                ? Game.Action.POWER : Game.Action.ROLL;
    }

    /** Energy change from the tile a route ends on, the only thing Easy looks at. */
    static int energyAt(Game view, List<Integer> route) {
        Evaluation eval = new Evaluation(view);
        Player me = view.getCurrent();
        return eval.doorEffect(Evaluation.Side.of(me), me.getRole(), route.get(route.size() - 1));
    }
}
