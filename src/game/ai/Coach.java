package game.ai;

import game.engine.*;
import game.engine.Game.Action;
import game.engine.cells.*;

import java.util.List;

/**
 * Plain-language hints for the practice match, from the race model the Medium computer uses. It only
 * reads what the player can see, never the coming dice or cards, and always answers in two short lines.
 */
public final class Coach {
    private Coach() {}

    /** Turns of advantage a decision must give away before the coach speaks up unasked. */
    static final double COSTLY = 1;

    /** What to do now, and why. */
    public static String hint(Game game) {
        Player me = game.getCurrent();
        Rules rules = game.getRules();
        if (game.getChoice() != null) {
            boolean brake = MediumPlayer.policy(game) == Action.BRAKE;
            return "Try " + (brake ? "Brake: " : "Move: ") + tile(game, brake) + ".\n"
                    + (brake ? "Move: " : "Brake: ") + tile(game, !brake) + ".";
        }
        if (me.isFrozen()) return "You are frozen.\nSkip this turn to thaw.";
        if (game.can(Action.POWER) && MediumPlayer.policy(game) == Action.POWER)
            return "Use your power now, then roll.\nIt is worth the " + rules.powerupCost() + " energy here.";
        if (game.recharging(me)) return "Press Charge.\nYou need " + me.energyNeeded() + " more energy.";
        return game.can(Action.POWER) ? "Just roll.\nKeep your energy for cell 99." : "Press Roll.\nCollect your own doors on the way.";
    }

    /** Why this decision, about to be made, is a costly one; null when it is fine. */
    public static String costly(Game game, Action action) {
        Evaluation eval = new Evaluation(game);
        Game.Choice choice = game.getChoice();
        if (choice != null) {
            boolean braked = action == Action.BRAKE;
            double brake = eval.routeValue(choice.brakeRoute()), move = eval.routeValue(choice.moveRoute());
            if ((braked ? move - brake : brake - move) < COSTLY) return null;
            return "That was costly: " + tile(game, braked) + ".\n"
                    + (braked ? "Move" : "Brake") + " was better: " + tile(game, !braked) + ".";
        }
        if (!game.can(Action.POWER)) return null;
        double gain = MediumPlayer.powerGain(eval);
        int cost = game.getRules().powerupCost();
        if (action == Action.POWER && gain < -MediumPlayer.POWER_MARGIN) return "That power cost " + cost + " energy.\nYou still need it for cell 99.";
        if (action == Action.ROLL && gain > 2 * COSTLY) return "Your power would have helped here.\nPress Power before you roll.";
        return null;
    }

    /** What waits at the end of one route, in a few words. */
    static String tile(Game game, boolean brake) {
        List<Integer> route = brake ? game.getChoice().brakeRoute() : game.getChoice().moveRoute();
        Board board = game.getBoard();
        int end = route.get(route.size() - 1);
        String effect = effect(game, end);
        if (route.size() == 1) return end == Constants.WINNING_POSITION ? effect : "cell " + end + effect;
        int from = route.get(0);
        return (board.getCellByIndex(from) instanceof ConveyorBelt ? "the belt on " + from + " goes to " + end
                : "the sign on " + from + " sends you back to " + end)
                + (effect.equals(EMPTY) ? "" : ", which" + effect);
    }

    private static final String EMPTY = " is empty";

    private static String effect(Game game, int end) {
        Board board = game.getBoard();
        Player me = game.getCurrent();
        Cell cell = board.getCellByIndex(end);
        int change = new Evaluation(game).doorEffect(Evaluation.Side.of(me), me.getRole(), end);
        if (end == Constants.WINNING_POSITION)
            return me.getEnergy() + change >= game.getRules().winningEnergy() ? "you win on 99" : "you can charge on 99";
        if (cell instanceof DoorCell door && !board.isActivated(end)) {
            if (door.getRole() == me.getRole()) return " pays you " + change;
            if (me.getEnergy() == 0) return " costs you nothing";
            return change == 0 ? " uses up your shield" : " costs you " + Math.min(-change, me.getEnergy());
        }
        if (cell instanceof CardCell) return " draws a card";
        if (cell instanceof MonsterCell station) {
            if (station.getCellMonster().getRole() == me.getRole()) return " gives a free power";
            int lost = Math.max(0, me.getEnergy() - station.getCellMonster().getEnergy());
            return lost == 0 ? " does nothing" : me.isShielded() ? " uses up your shield" : " costs you " + lost;
        }
        return EMPTY;
    }
}
