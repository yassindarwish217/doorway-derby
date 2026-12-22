package game.ai;

import game.engine.*;
import game.engine.cards.*;
import game.engine.cells.*;
import game.engine.monsters.MonsterClass;

import java.util.List;

/**
 * The race model behind Medium, and Hard's score for a sampled future that has not finished. Every
 * term uses only what both players can see, and every value is measured in turns.
 *
 * <ul>
 *   <li><b>Turns to win</b>: own turns to reach cell 99 at the class's average speed (using any speed
 *       charges left), plus the turns of finish recharge needed for the energy still missing on arrival.</li>
 *   <li><b>Energy on arrival</b>: current energy, plus every unused own-team door ahead weighted by the
 *       chance of stopping on it (higher with the brake option, lower at high speed), minus the expected
 *       sock penalties ahead and the opposing door on 99. Doors and penalties use the class's real reward.</li>
 *   <li><b>Advantage</b>: the rival's turns to win minus mine, minus a large penalty times the chance
 *       that the rival wins on its very next turn (a threat that no average can show).</li>
 * </ul>
 * The model ignores what a rival could still do to me later (cards, theft, freezes). Medium accepts
 * that; Hard covers it by playing sampled futures through the real engine.
 */
final class Evaluation {
    /** Chance of stopping on a given cell is about LANDING / average move (two stops per roll with the brake). */
    static final double LANDING = 1.6;
    /** Turns that a certain win, or loss, on the very next turn is worth beyond the race estimate. */
    static final double DECISIVE = 8;

    /** One monster's visible state, changed on copies to project an option. */
    record Side(Player who, int position, int energy, int speedTurns, boolean frozen, boolean shielded) {
        static Side of(Player p) {
            return new Side(p, p.getPosition(), p.getEnergy(), p.getSpeedTurns(), p.isFrozen(), p.isShielded());
        }
        Side at(int cell) { return new Side(who, cell, energy, speedTurns, frozen, shielded); }
        Side energy(int value) { return new Side(who, position, Math.max(0, value), speedTurns, frozen, shielded); }
        Side speed(int turns) { return new Side(who, position, energy, turns, frozen, shielded); }
        Side frozen(boolean value) { return new Side(who, position, energy, speedTurns, value, shielded); }
        Side shielded(boolean value) { return new Side(who, position, energy, speedTurns, frozen, value); }
        /** The shield would take this loss. Without energy there is nothing to block and the shield stays. */
        boolean absorbs(Rules rules) { return shielded && (energy > 0 || !rules.keepIdleShield()); }
        MonsterClass type() { return who.getMonster().type(); }
    }

    private final Game game;
    private final Rules rules;
    private final Board board;

    Evaluation(Game game) {
        this.game = game;
        rules = game.getRules();
        board = game.getBoard();
    }

    Game game() { return game; }
    Rules rules() { return rules; }

    /** Energy gained per turn on the finish; without a recharge rule a lap is treated as slow income. */
    double rechargeRate() { return rules.finishRecharge() > 0 ? rules.finishRecharge() : 75; }

    double meanMove(Side s, boolean boosted) {
        MonsterClass type = s.type();
        if (type == MonsterClass.DASHER) return rules.extraSteps() + (boosted ? rules.dasherBoostMoves() : rules.dasherMoves()).mean();
        if (type == MonsterClass.MULTITASKER) return rules.extraSteps() + (boosted ? 3.5 : rules.multitaskerMoves().mean());
        return rules.extraSteps() + 3.5;
    }

    /** Cells this side moves for a die face, as the engine computes it. */
    int distance(Side s, int die) { return rules.extraSteps() + s.who().getMonster().distance(die, s.speedTurns() > 0, rules); }

    /** Energy change from landing on a fresh door now, with the current (possibly confused) role. */
    int doorEffect(Side s, Role role, int index) {
        if (!(board.getCellByIndex(index) instanceof DoorCell door) || board.isActivated(index)) return 0;
        if (door.getRole() == role) return (int) s.who().getMonster().reward(door.getEnergy(), rules);
        return s.shielded() ? 0 : -door.getEnergy() * rules.opposingDoorPenaltyPercent() / 100;
    }

    /** Expected own turns until this side wins if nobody interferes. {@code usedDoor} counts as spent. */
    double turnsToWin(Side s, int usedDoor) {
        double turns = s.frozen() ? 1 : 0;
        int need = rules.winningEnergy();
        if (s.position() == Constants.WINNING_POSITION) return turns + Math.max(0, need - s.energy()) / rechargeRate();
        double normal = meanMove(s, false);
        double boosted = s.speedTurns() > 0 ? meanMove(s, true) : normal;
        double boostCells = s.speedTurns() * boosted;
        int cells = Constants.WINNING_POSITION - s.position();
        turns += cells <= boostCells ? cells / boosted : s.speedTurns() + (cells - boostCells) / normal;

        Role team = s.who().getOriginalRole();
        double energy = s.energy();
        for (int c = s.position() + 1; c < Constants.WINNING_POSITION; c++) {
            Cell tile = board.getCellByIndex(c);
            double land = Math.min(1, LANDING / (c - s.position() <= boostCells ? boosted : normal));
            if (tile instanceof DoorCell door && door.getRole() == team && c != usedDoor && !board.isActivated(c))
                energy += land * s.who().getMonster().reward(door.getEnergy(), rules);
            else if (tile instanceof ContaminationSock)
                energy -= land * rules.slipPenalty() / 2.0;   // the brake usually avoids a sock
        }
        if (Constants.WINNING_POSITION != usedDoor) energy += doorEffect(s, team, Constants.WINNING_POSITION);
        return turns + Math.max(0, need - energy) / rechargeRate();
    }

    /** Chance that this side wins on its next own turn by rolling or recharging, before any power. */
    double winsNextTurn(Side s) {
        if (s.frozen()) return 0;
        int need = rules.winningEnergy();
        if (s.position() == Constants.WINNING_POSITION)
            return rules.finishRecharge() > 0 && need - s.energy() <= rules.finishRecharge() ? 1 : 0;
        if (s.energy() + doorEffect(s, s.who().getOriginalRole(), Constants.WINNING_POSITION) < need) return 0;
        int faces = 0;
        for (int die = 1; die <= 6; die++)
            if (s.position() + distance(s, die) >= Constants.WINNING_POSITION) faces++;
        return faces / 6.0;
    }

    /** My advantage in turns: positive means I am expected to win first. */
    double advantage(Side me, Side rival, int usedDoor) {
        return turnsToWin(rival, usedDoor) - turnsToWin(me, usedDoor) - DECISIVE * winsNextTurn(rival);
    }

    /** Probability-like score in [0, 1] for an unfinished future: a logistic of the advantage. */
    double winChance(Side me, Side rival, boolean myTurnNext) {
        double edge = advantage(me, rival, -1) + (myTurnNext ? 0.5 : -0.5);
        return 1 / (1 + Math.exp(-edge / 3));
    }

    /** The two sides after this side's power, paid or free from an allied station. */
    Side[] power(Side me, Side rival, boolean paid) {
        if (paid) me = me.energy(me.energy() - rules.powerupCost());
        switch (me.type()) {
            case DASHER: return new Side[]{me.speed(rules.dasherBoostDuration()), rival};
            case MULTITASKER: return new Side[]{me.speed(rules.multitaskerBoostDuration()), rival};
            case DYNAMO: return new Side[]{me, rival.frozen(true)};
            default:
                if (rival.shielded()) rival = rival.shielded(false);
                else {
                    int taken = Math.min(rules.schemerSteal(), rival.energy());
                    me = me.energy(me.energy() + taken);
                    rival = rival.energy(rival.energy() - taken);
                }
                int stations = 0;
                for (Player station : board.getStationedMonsters())
                    stations += Math.min(rules.schemerStationSteal(), station.getEnergy());
                return new Side[]{me.energy(me.energy() + stations), rival};
        }
    }

    /** The two sides after the mover draws this card. */
    Side[] card(Card card, Side me, Side rival) {
        if (card instanceof SwapperCard) {
            if (me.position() < rival.position()) return new Side[]{me.at(rival.position()), rival.at(me.position())};
        } else if (card instanceof ShieldCard) {
            return new Side[]{me.shielded(true), rival.shielded(false)};
        } else if (card instanceof EnergyStealCard steal) {
            if (rival.shielded()) return new Side[]{me, rival.shielded(false)};
            int taken = Math.min(steal.getEnergy(), rival.energy());
            return new Side[]{me.energy(me.energy() + taken), rival.energy(rival.energy() - taken)};
        } else if (card instanceof StartOverCard) {
            int back = rules.resetSetback();
            if (card.isLucky())
                return new Side[]{me, rival.at(back == 0 ? 0 : Math.max(0, rival.position() - back))};
            return new Side[]{me.at(back == 0 ? 0 : Math.max(0, me.position() - back)), rival};
        }
        return new Side[]{me, rival};   // Confusion: a short role swap, treated as neutral
    }

    /**
     * Advantage after the current player takes this route: penalties on the way, then the final tile.
     * A card cell is valued as the average over the full deck, weighted by rarity.
     */
    double routeValue(List<Integer> route) {
        Player mover = game.getCurrent();
        Player other = mover == game.getPlayer() ? game.getOpponent() : game.getPlayer();
        Side me = Side.of(mover), rival = Side.of(other);
        if (me.speedTurns() > 0) me = me.speed(me.speedTurns() - 1);
        for (int i = 0; i < route.size() - 1; i++) {
            if (!(board.getCellByIndex(route.get(i)) instanceof ContaminationSock)) continue;
            me = me.absorbs(rules) ? me.shielded(false) : me.energy(me.energy() - rules.slipPenalty());
        }
        int end = route.get(route.size() - 1);
        me = me.at(end);
        Cell tile = board.getCellByIndex(end);
        int used = -1;
        if (tile instanceof DoorCell door && !board.isActivated(end)) {
            int change = doorEffect(me, mover.getRole(), end);
            if (door.getRole() != mover.getRole() && me.absorbs(rules)) me = me.shielded(false);
            else used = end;
            me = me.energy(me.energy() + change);
        }
        if (end == Constants.WINNING_POSITION && me.energy() >= rules.winningEnergy()) return 1e9;
        if (tile instanceof MonsterCell cell) {
            Player station = cell.getCellMonster();
            if (station.getRole() == mover.getRole()) {
                Side[] after = power(me, rival, false);
                me = after[0];
                rival = after[1];
            } else if (me.energy() > station.getEnergy()) {
                me = me.shielded() ? me.shielded(false) : me.energy(station.getEnergy());
            }
        } else if (tile instanceof CardCell) {
            if (rules.holdsCards() && mover.heldCard() == null)
                return advantage(me.energy(me.energy() + rules.cardTrade()), rival, used);
            double total = 0, value = 0;
            Card previous = null;
            List<Card> deck = board.getCardDistribution();
            for (Card card : deck) {
                if (card != previous) {   // copies of one card are adjacent; value each card once
                    Side[] after = card(card, me, rival);
                    value = advantage(after[0], after[1], used);
                    previous = card;
                }
                total += value;
            }
            return total / deck.size();
        }
        return advantage(me, rival, used);
    }
}
