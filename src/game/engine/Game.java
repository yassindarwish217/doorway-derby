package game.engine;

import game.engine.cards.Card;
import game.engine.monsters.Monster;
import game.engine.monsters.MonsterClass;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

import static game.engine.GameEvent.Kind.*;

/** Single-writer match. UI, computer and headless callers use the same commands. */
public final class Game {
    /** POWER, PLAY_CARD and TRADE_CARD share one optional pre-roll slot. MOVE or BRAKE answer a roll that left a movement choice. */
    public enum Action { POWER, ROLL, MOVE, BRAKE, PLAY_CARD, TRADE_CARD }
    public enum Rejection { GAME_OVER, WRONG_ACTOR, STALE_TURN, FROZEN, ALREADY_USED, INSUFFICIENT_ENERGY,
        CHOICE_PENDING, NO_CHOICE, NO_CARD }

    /**
     * A rolled die waiting for the mover's decision: the full distance or one cell short.
     * Each route lists every stop, ending on the tile whose effect will resolve.
     */
    public record Choice(int die, int distance, List<Integer> moveRoute, List<Integer> brakeRoute) {
        public Choice {
            moveRoute = List.copyOf(moveRoute);
            brakeRoute = List.copyOf(brakeRoute);
        }
        public int moveDestination() { return moveRoute.get(moveRoute.size() - 1); }
        public int brakeDestination() { return brakeRoute.get(brakeRoute.size() - 1); }
    }

    /** Capture actor identity and turn when scheduling input, including delayed computer actions. */
    public record Command(Player actor, int turn, Action action) {
        public Command {
            Objects.requireNonNull(actor);
            Objects.requireNonNull(action);
        }
    }

    public record Result(Rejection rejection, List<GameEvent> events, Card drawn) {
        public Result { events = List.copyOf(events); }
        public boolean accepted() { return rejection == null; }
    }

    /**
     * Match setup. Side is the first player's team. A null class picks the first monster of that team
     * in the seeded shuffle, exactly like the desktop game; a class restricts that pick for experiments.
     */
    public record Setup(Role side, long seed, Rules rules, MonsterClass playerClass, MonsterClass opponentClass) {
        public Setup {
            Objects.requireNonNull(side);
            Objects.requireNonNull(rules);
        }
        public Setup(Role side, long seed, Rules rules) { this(side, seed, rules, null, null); }
    }

    private final long seed;
    private final Rules rules;
    private final MatchRandom dice;
    private final Board board;
    private final Player player;
    private final Player opponent;
    private Player current;
    private int lastDiceRoll;
    private int turn = 1;
    private boolean powerUsed;
    private boolean cardUsed;
    public boolean actionUsed() { return powerUsed || cardUsed; }
    private Choice pending;

    public Game(Role side) throws IOException { this(side, new Random().nextLong()); }

    public Game(Role side, long seed) throws IOException { this(side, seed, Rules.CLASSIC); }

    public Game(Role side, long seed, Rules rules) throws IOException {
        this(Content.load(), new Setup(side, seed, rules));
    }

    public Game(Content content, Setup setup) {
        seed = setup.seed();
        rules = setup.rules();
        MatchRandom random = new MatchRandom(seed);
        dice = new MatchRandom(random.nextLong());
        MatchRandom deck = new MatchRandom(random.nextLong());
        List<Monster> roster = new ArrayList<>(content.roster());
        random.shuffle(roster);
        player = select(roster, setup.side(), setup.playerClass());
        opponent = select(roster, setup.side().opposite(), setup.opponentClass());
        if (rules.startingEnergy() >= 0) {
            player.setEnergy(rules.startingEnergy());
            opponent.setEnergy(rules.startingEnergy());
        }
        opponent.setEnergy(opponent.getEnergy() + rules.secondSeatEnergy());
        current = player;
        board = new Board(content.cells(), content.cards(),
                roster.stream().map(m -> new Player(m, rules)).toList(), player, opponent, deck);
    }

    /** Where one racer stands in a prepared position. */
    public record Spot(int cell, int energy, boolean shielded, int confusionTurns) {
        public Spot(int cell, int energy) { this(cell, energy, false, 0); }
    }

    /**
     * A match that opens in the middle of a race, for the lessons only. Everything after the opening
     * is an ordinary match: same rules, same commands, dice and deck from the setup's seed.
     */
    public static Game prepared(Content content, Setup setup, Spot first, Spot second, List<Integer> usedDoors) {
        Game game = new Game(content, setup);
        game.player.take(first);
        game.opponent.take(second);
        usedDoors.forEach(game.board::activate);
        return game;
    }

    private Player select(List<Monster> roster, Role side, MonsterClass type) {
        Monster selected = roster.stream()
                .filter(m -> m.getRole() == side && (type == null || m.type() == type))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(
                        "Roster has no " + side + (type == null ? "" : " " + type.displayName())));
        roster.remove(selected);
        return new Player(selected, rules);
    }

    private Game(Game source) { this(source, null); }

    /** Copy; a non-null planning seed replaces the hidden dice stream and undrawn card order. */
    private Game(Game source, Long planningSeed) {
        rules = source.rules;
        player = new Player(source.player);
        opponent = new Player(source.opponent);
        if (planningSeed == null) {
            seed = source.seed;
            dice = source.dice.copy();
            board = new Board(source.board, player, opponent, null);
        } else {
            seed = planningSeed;
            // Salted, so even a planning seed equal to a match seed never reproduces that match's streams.
            MatchRandom planning = new MatchRandom(planningSeed ^ 0x6A09E667F3BCC909L);
            dice = new MatchRandom(planning.nextLong());
            board = new Board(source.board, player, opponent, new MatchRandom(planning.nextLong()));
        }
        current = source.current == source.player ? player : opponent;
        turn = source.turn;
        lastDiceRoll = source.lastDiceRoll;
        powerUsed = source.powerUsed;
        cardUsed = source.cardUsed;
        pending = source.pending;
    }

    /** Opaque in-memory checkpoint. Each restore is independent, even mid-turn. */
    public static final class Snapshot {
        private final Game state;
        private Snapshot(Game game) { state = new Game(game); }
        public Game restore() { return new Game(state); }
    }

    public Snapshot snapshot() { return new Snapshot(this); }

    /**
     * Every value that defines this match from now on, in a fixed order: mode, turn phase, pending
     * choice, both racers (energy, position, statuses and their remaining durations, held card), the
     * stationed monsters, spent doors, the undrawn deck in draw order, the drawn cards since the last
     * refill and both random streams. Two games with equal states play identically for equal input.
     * Saved matches store this map and compare it after a restore, so a file whose replay no longer
     * reaches the same state (changed CSV content, edited file) is rejected instead of resumed.
     */
    public java.util.Map<String, String> state() {
        var state = new java.util.LinkedHashMap<String, String>();
        state.put("rules", rules.name());
        state.put("seed", Long.toString(seed));
        state.put("turn", Integer.toString(turn));
        state.put("current", current.getName());
        state.put("lastDie", Integer.toString(lastDiceRoll));
        state.put("powerUsed", Boolean.toString(powerUsed));
        state.put("cardUsed", Boolean.toString(cardUsed));
        state.put("choice", pending == null ? "none" : pending.die() + ":" + pending.distance() + ":"
                + pending.moveRoute() + ":" + pending.brakeRoute());
        for (Player p : List.of(player, opponent)) {
            String key = p == player ? "player." : "opponent.";
            state.put(key + "name", p.getName());
            state.put(key + "class", p.getMonster().type().name());
            state.put(key + "team", p.getOriginalRole().name());
            state.put(key + "energy", Integer.toString(p.getEnergy()));
            state.put(key + "position", Integer.toString(p.getPosition()));
            state.put(key + "frozen", Boolean.toString(p.isFrozen()));
            state.put(key + "shielded", Boolean.toString(p.isShielded()));
            state.put(key + "confusion", Integer.toString(p.getConfusionTurns()));
            state.put(key + "speed", Integer.toString(p.getSpeedTurns()));
            state.put(key + "held", p.heldCard() == null ? "none" : p.heldCard().getName());
        }
        state.put("stations", String.join(",", board.getStationedMonsters().stream()
                .map(s -> s.getName() + "@" + s.getPosition() + ":" + s.getEnergy()).toList()));
        state.put("doors", board.activatedDoors().toString());
        List<String> undrawn = board.undrawn().stream().map(Card::getName).toList();
        state.put("deck", String.join(",", undrawn));
        List<String> drawn = new ArrayList<>(board.getCardDistribution().stream().map(Card::getName).toList());
        for (String name : undrawn) drawn.remove(name);
        state.put("discards", String.join(",", drawn));
        state.put("random.dice", Long.toHexString(dice.state()));
        state.put("random.deck", Long.toHexString(board.deckRandomState()));
        return state;
    }

    /**
     * An isolated copy for computer planning. Everything a player can see is kept: positions, energy,
     * statuses, used doors, the pending choice, the turn and which cards are still undrawn (public by
     * counting the draws since the last refill). The two hidden parts are replaced: the future dice and
     * the order of the undrawn cards come only from {@code planningSeed}, and {@link #getSeed()} of the
     * copy returns that seed. A plan made on the copy therefore cannot depend on the real dice, the
     * real deck order or the match seed, and nothing done to the copy reaches this game.
     */
    public Game planningCopy(long planningSeed) { return new Game(this, planningSeed); }
    public long getSeed() { return seed; }
    public Rules getRules() { return rules; }
    public Board getBoard() { return board; }
    public Player getPlayer() { return player; }
    public Player getOpponent() { return opponent; }
    public Player getCurrent() { return current; }
    public int getLastDiceRoll() { return lastDiceRoll; }
    public int getTurnNumber() { return turn; }
    public boolean isPowerUsed() { return powerUsed; }
    /** The current roll's movement options, or null when no decision is waiting. */
    public Choice getChoice() { return pending; }
    public Player getWinner() {
        if (player.hasWon()) return player;
        return opponent.hasWon() ? opponent : null;
    }

    /** Under a recharge rule, an underfunded monster on the finish recharges instead of rolling. */
    public boolean recharging(Player p) { return rules.finishRecharge() > 0 && p.atFinish() && !p.hasWon(); }

    /** Energy the unopened finish door would take from this racer on arrival; 0 when it pays, is used or is shielded. */
    public int finishToll(Player p) {
        int finish = Constants.WINNING_POSITION;
        if (p.atFinish() || p.isShielded() || board.isActivated(finish)
                || !(board.getCellByIndex(finish) instanceof game.engine.cells.DoorCell door) || door.getRole() == p.getRole()) return 0;
        return door.getEnergy() * rules.opposingDoorPenaltyPercent() / 100;
    }

    public Command command(Action action) { return new Command(current, turn, action); }

    /** Returns null for a legal command. Checking legality consumes no randomness. */
    public Rejection rejection(Command command) {
        if (getWinner() != null) return Rejection.GAME_OVER;
        if (command.turn() != turn) return Rejection.STALE_TURN;
        if (command.actor() != current) return Rejection.WRONG_ACTOR;
        boolean answer = command.action() == Action.MOVE || command.action() == Action.BRAKE;
        if (pending != null) return answer ? null : Rejection.CHOICE_PENDING;
        if (answer) return Rejection.NO_CHOICE;
        if (command.action() != Action.ROLL) {
            if (current.isFrozen()) return Rejection.FROZEN;
            if (actionUsed()) return Rejection.ALREADY_USED;
            if (command.action() != Action.POWER) return current.held == null ? Rejection.NO_CARD : null;
            if (current.getEnergy() < rules.powerupCost()) return Rejection.INSUFFICIENT_ENERGY;
        }
        return null;
    }

    public boolean can(Action action) { return rejection(command(action)) == null; }

    /** Rejected input has no side effects. A legal roll always spends one turn, even if blocked. */
    public Result submit(Command command) {
        Rejection rejected = rejection(command);
        if (rejected != null) return new Result(rejected, List.of(), null);
        List<GameEvent> events = new ArrayList<>();
        Player other = current == player ? opponent : player;
        Effects effects = new Effects(rules, board, current, other, events);
        if (command.action() == Action.POWER) {
            effects.power(true);
            powerUsed = true;
        } else if (command.action() == Action.PLAY_CARD || command.action() == Action.TRADE_CARD) {
            effects.useCard(command.action() == Action.TRADE_CARD);
            cardUsed = true;
        } else {
            if (command.action() != Action.ROLL) {
                effects.advance(command.action() == Action.MOVE ? pending.distance() : pending.distance() - 1);
                pending = null;
            } else if (current.isFrozen()) {
                current.setFrozen(false);
                lastDiceRoll = 0;
                events.add(new GameEvent(SKIP, current.getName(), 1, 0, "Thawed"));
            } else if (recharging(current)) {
                lastDiceRoll = 0;
                effects.recharge();
            } else {
                lastDiceRoll = dice.nextInt(6) + 1;
                effects.rolled(lastDiceRoll);
                int distance = effects.distance(lastDiceRoll);
                List<Integer> move = board.legalRoute(rules, current, other, distance);
                List<Integer> brake = rules.brakeChoice() && distance >= 2
                        ? board.legalRoute(rules, current, other, distance - 1) : null;
                if (move != null && brake != null && !move.equals(brake)) {
                    // Two different legal destinations: wait for MOVE or BRAKE. Only one legal: take it.
                    pending = new Choice(lastDiceRoll, distance, move, brake);
                    events.add(new GameEvent(CHOICE, current.getName(), pending.moveDestination(),
                            pending.brakeDestination(), "Move or brake"));
                    return new Result(null, events, null);
                }
                effects.advance(move == null && brake != null ? distance - 1 : distance);
            }
            effects.finishTurn();
            if (getWinner() == null) {
                current = other;
                powerUsed = cardUsed = false;
                turn++;
                events.add(new GameEvent(TURN, current.getName(), turn - 1, turn, "Next turn"));
            }
        }
        Player winner = getWinner();
        if (winner != null) events.add(new GameEvent(WIN, winner.getName(), turn, turn, "Victory"));
        return new Result(null, events, effects.drawn());
    }

    /** Convenience for immediate, synchronous roll or thaw. */
    public Result playTurn() { return submit(command(Action.ROLL)); }
}
