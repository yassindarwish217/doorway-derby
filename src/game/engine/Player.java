package game.engine;

import game.engine.monsters.Monster;
import game.engine.cards.Card;

/** Read-only to clients. The engine also uses this state for stationary monsters. */
public final class Player {
    private final Monster monster;
    private final Rules rules;
    private int energy;
    private int position;
    private boolean frozen;
    boolean shielded;
    int confusionTurns;
    int speedTurns;
    Card held;

    public Card heldCard() { return held; }

    Player(Monster monster, Rules rules) {
        this.monster = monster;
        this.rules = java.util.Objects.requireNonNull(rules);
        energy = monster.getEnergy();
    }

    Player(Player source) {
        monster = source.monster;
        rules = source.rules;
        energy = source.energy;
        position = source.position;
        frozen = source.frozen;
        shielded = source.shielded;
        confusionTurns = source.confusionTurns;
        speedTurns = source.speedTurns;
        held = source.held;
    }

    public Monster getMonster() { return monster; }
    public String getName() { return monster.getName(); }
    public Role getOriginalRole() { return monster.getRole(); }
    public Role getRole() { return isConfused() ? getOriginalRole().opposite() : getOriginalRole(); }
    public int getEnergy() { return energy; }
    public int getPosition() { return position; }
    public boolean isFrozen() { return frozen; }
    public boolean isShielded() { return shielded; }
    public boolean isConfused() { return confusionTurns > 0; }
    public int getConfusionTurns() { return confusionTurns; }
    public int getSpeedTurns() { return speedTurns; }
    public int energyNeeded() { return Math.max(0, rules.winningEnergy() - energy); }
    public boolean atFinish() { return position == Constants.WINNING_POSITION; }
    public boolean hasWon() { return atFinish() && energyNeeded() == 0; }

    void take(Game.Spot spot) {
        setPosition(spot.cell());
        setEnergy(spot.energy());
        shielded = spot.shielded();
        confusionTurns = spot.confusionTurns();
    }

    void setFrozen(boolean frozen) { this.frozen = frozen; }
    void setEnergy(int energy) {
        if (energy < 0) throw new IllegalArgumentException("Negative energy");
        this.energy = energy;
    }
    void setPosition(int position) {
        this.position = java.util.Objects.checkIndex(position, Constants.BOARD_SIZE);
    }
}
