package game.ai;

import game.engine.Game;
import game.engine.Player;
import game.engine.cards.*;

import java.util.SplittableRandom;

/**
 * Medium: a deterministic one-turn evaluation with the {@link Evaluation race model}.
 *
 * <ul>
 *   <li>Move or brake: the route with the larger advantage after its tile resolves. This weighs the
 *       door, sock, station or card on each route, the doors each route leaves for later, denying the
 *       rival a door, and an immediate win.</li>
 *   <li>Power: bought when the projected advantage after paying beats rolling without it by a margin.
 *       That covers saving versus spending (a power that costs recharge turns is refused), class
 *       strengths (speed for movers, freeze and theft against a rival close to winning) and threats
 *       (a rival who would win next turn).</li>
 * </ul>
 * It uses no randomness, so it is also Hard's playout policy.
 */
final class MediumPlayer extends ComputerPlayer {
    /** Turns of advantage a power must add before Medium pays for it. */
    static final double POWER_MARGIN = 0.25;

    MediumPlayer(long seed, Budget budget) { super(Difficulty.MEDIUM, seed, budget); }

    @Override Game.Action decide(Game view, SplittableRandom random, Decision control) { return policy(view); }

    /** The Medium decision for the current player of any game, without copying it. */
    static Game.Action policy(Game game) {
        Evaluation eval = new Evaluation(game);
        Game.Choice choice = game.getChoice();
        if (choice != null)
            return eval.routeValue(choice.brakeRoute()) > eval.routeValue(choice.moveRoute())
                    ? Game.Action.BRAKE : Game.Action.MOVE;
        if (game.can(Game.Action.PLAY_CARD)) {
            Player me = game.getCurrent();
            Player rival = me == game.getPlayer() ? game.getOpponent() : game.getPlayer();
            Card held = me.heldCard();
            if (me.atFinish() && me.energyNeeded() <= game.getRules().cardTrade()) return Game.Action.TRADE_CARD;
            if (held instanceof SwapperCard) {
                if (rival.getPosition() - me.getPosition() > 6 || rival.atFinish() && !me.atFinish())
                    return Game.Action.PLAY_CARD;
                if (!me.atFinish()) return Game.Action.ROLL;
            }
            if (held instanceof StartOverCard && held.isLucky()) {
                if (rival.getPosition() >= 12) return Game.Action.PLAY_CARD;
                if (!me.atFinish()) return Game.Action.ROLL;
            }
            if (held instanceof EnergyStealCard && rival.getEnergy() >= 50 && !rival.isShielded()
                    || held instanceof ShieldCard && !me.isShielded() && !me.atFinish())
                return Game.Action.PLAY_CARD;
            if (!game.can(Game.Action.POWER) || powerGain(eval) <= 1) return Game.Action.TRADE_CARD;
        }
        if (!game.can(Game.Action.POWER)) return Game.Action.ROLL;
        return powerGain(eval) > POWER_MARGIN ? Game.Action.POWER : Game.Action.ROLL;
    }

    /** Advantage of buying the power now over rolling without it, in turns. */
    static double powerGain(Evaluation eval) {
        Game game = eval.game();
        Player mover = game.getCurrent();
        Player other = mover == game.getPlayer() ? game.getOpponent() : game.getPlayer();
        Evaluation.Side me = Evaluation.Side.of(mover), rival = Evaluation.Side.of(other);
        Evaluation.Side[] after = eval.power(me, rival, true);
        return value(eval, after[0], after[1]) - value(eval, me, rival);
    }

    /** Advantage before my roll, counting my own chance to win with it. */
    private static double value(Evaluation eval, Evaluation.Side me, Evaluation.Side rival) {
        double win = eval.winsNextTurn(me), ahead = eval.advantage(me, rival, -1);
        // Winning now is never worth less than being far ahead, or a clear leader would pay away a win.
        return win * Math.max(Evaluation.DECISIVE, ahead) + (1 - win) * ahead;
    }
}
