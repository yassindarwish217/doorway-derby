package game.progress;

import game.engine.Content;
import game.engine.Game;
import game.engine.Game.Action;
import game.engine.Game.Spot;
import game.engine.GameEvent;
import game.engine.Player;
import game.engine.Role;
import game.engine.Rules;
import game.engine.monsters.MonsterClass;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static game.engine.GameEvent.Kind.*;

/**
 * The six mini lessons. Each is one to three short scenes on the normal engine and the real board:
 * the learner stands somewhere, takes a real decision with every legal button enabled, sees the
 * result, and reads why it happened. Any scene can be tried again and any lesson played alone.
 *
 * <p>Outside the power and winning lessons the learner cannot afford a power, so no scene can lose its
 * way. The learner is always Cragvolt, a Scarer Dynamo, against Skimfin, a Laugher Dasher. A scene's
 * seed fixes its dice and deck; LessonTest plays every possible answer of every scene.
 */
public enum Lesson {
    MOVING("Move and brake", "Roll, then pick where to stop",
            new Scene(2, new Spot(46, 300), new Spot(8, 100), List.of(51),
                    run -> run.choosing() ? "Move goes to the blue cell. Brake stops on the gold cell.\nWhere do you want to stop?"
                            : "You are Cragvolt, on cell 46. The goal is cell 99.\nPress Roll.",
                    run -> !run.answered() ? null : run.at() == 62
                            ? good("The belt on 52 carried you to 62.\nGreen arrows always push you forward.")
                            : retry("You stopped on 51, and nothing happened.\nOne more cell was a belt to 62. Try Move.")),
            new Scene(7, new Spot(38, 300), new Spot(8, 100), List.of(41),
                    run -> run.choosing() ? "Move ends on the red sign on 42.\nMove or Brake?" : "Same rule, new place.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.BRAKE)
                            ? good("Good brake. The red sign on 42 sends you back\n12 cells and takes 100 energy.")
                            : retry("The red sign sent you back to " + run.at() + " and took " + -run.energy() + " energy.\nTry Brake."))),

    DOORS("Doors and energy", "Open your doors, avoid theirs",
            new Scene(3, new Spot(62, 300), new Spot(8, 100), List.of(),
                    run -> run.choosing() ? "Cell 65 has fangs. That is a Scarer door.\nMove or Brake?"
                            : "You are a Scarer. You need 1800 energy to win.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.MOVE)
                            ? good("Your own door paid " + run.energy() + " energy.\nEach door works once, then shows an X.")
                            : retry("Safe, but you got no energy.\nThe door on 65 pays Scarers. Try Move.")),
            new Scene(3, new Spot(68, 300), new Spot(8, 100), List.of(),
                    run -> run.choosing() ? "Cell 71 has a smile. That is a Laugher door.\nMove or Brake?" : "Another door is ahead.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.BRAKE)
                            ? good("Good brake. Laugher doors pay Laughers\nand take energy from you.")
                            : retry("The Laugher door took " + -run.energy() + " energy.\nTry Brake."))),

    SPECIAL_CELLS("Special cells", "Stations help friends, rob rivals",
            new Scene(9, new Spot(50, 300), new Spot(80, 400), List.of(),
                    run -> run.choosing() ? "A friend waits on 54. Your own door is on 53.\nBoth help you. Which one?"
                            : "Monsters wait at stations along the track.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.MOVE)
                            ? good("A friend uses your power for free.\n" + run.rival() + " is frozen and skips a turn.")
                            : good("Your door paid " + run.energy() + " energy.\nThe friend on 54 would have frozen " + run.rival() + " for free.")),
            new Scene(7, new Spot(30, 340), new Spot(80, 400), List.of(33),
                    run -> run.choosing() ? "The monster on 34 is a Laugher. You have 340 energy.\nMove or Brake?" : "This station is not friendly.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.BRAKE)
                            ? good("Good brake. A rival station leaves you\nonly as much energy as it has.")
                            : retry("The rival station took " + -run.energy() + " energy.\nTry Brake."))),

    CARDS("Cards and statuses", "Take a chance, watch your status",
            new Scene(5, new Spot(80, 300), new Spot(95, 700), List.of(),
                    run -> run.choosing() ? "Gold cell 86 gives a card. Door 85 pays you.\nTake a chance, or take the energy?"
                            : run.rival() + " is ahead on 95.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.MOVE)
                            ? good("Position Swap! You took " + run.rival() + "’s place on 95.\nCards can also hurt you. Press C to see them all.")
                            : good("A safe " + run.energy() + " energy.\nThe card on 86 was a surprise. Try Move to see it.")),
            new Scene(3, new Spot(68, 300, false, 3), new Spot(8, 100), List.of(),
                    run -> run.choosing() ? "Confused means doors treat you as a Laugher.\nCell 71 is a Laugher door. Move or Brake?"
                            : "You are confused. Look at your panel.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.MOVE)
                            ? good("The Laugher door paid you " + run.energy() + " energy.\nConfusion swaps the doors for a few turns.")
                            : retry("Safe, but while confused\nLaugher doors pay you. Try Move.")),
            new Scene(3, new Spot(68, 300, true, 0), new Spot(8, 100), List.of(),
                    run -> run.choosing() ? "71 is a Laugher door again, but you have a shield.\nUse it now, or save it?"
                            : "Now you have a shield. It blocks one loss.\nPress Roll.",
                    run -> !run.answered() ? null : run.took(Action.MOVE)
                            ? good("The shield blocked the loss, then broke.\nYou are one cell further.")
                            : good("You kept the shield for later.\nIt will block the next loss or theft."))),

    POWERS("Powers", "Spend energy at the right moment",
            new Scene(18, new Spot(92, 2300), new Spot(97, 1900), List.of(93),
                    run -> run.choosing() ? "Move or Brake.\n" + (run.used(POWER) ? run.rival() + " is frozen." : run.rival() + " is about to win!")
                            : run.used(POWER) ? run.rival() + " is frozen and will skip a turn.\nNow press Roll."
                            : run.rival() + " wins on the next turn!\nYour power freezes a rival. Power or Roll?",
                    run -> run.used(SKIP) ? good(run.rival() + " skipped the winning turn.\nThat power was worth 350 energy.")
                            : run.used(WIN) ? retry(run.rival() + " rolled and won.\nTry Power before you Roll.") : null),
            new Scene(2, new Spot(95, 1950), new Spot(20, 400), List.of(),
                    run -> run.used(POWER) ? "You paid 350 energy.\nPress Roll."
                            : "You have 1950 energy and are close to 99.\nPower or Roll?",
                    run -> run.used(WIN) ? good("You won with your energy still in hand.\nA power costs 350. Keep enough to win.")
                            : run.at() == 99 ? retry("You are on 99, but " + run.missing() + " energy short.\nThe power cost 350. Try Roll first.") : null)),

    WINNING("Winning", "Cell 99 with enough energy",
            new Scene(2, new Spot(93, 1750), new Spot(20, 400), List.of(),
                    run -> run.choosing() ? "Cell 98 has a red sign.\nMove or Brake?"
                            : run.at() == 99 ? "You need " + run.missing() + " more. The door on 99 costs Scarers 100.\nPress Charge."
                            : "To win, stand on 99 with 1800 energy.\nPress Roll.",
                    run -> run.used(POWER) ? spent() : run.used(WIN) ? good("You win! Short of energy on 99?\nCharge gives 150 each turn.")
                            : run.answered() && run.at() != 99 ? retry("The sign on 98 sent you back to " + run.at() + ".\nTry Move.") : null),
            new Scene(293, new Spot(87, 1500), new Spot(10, 300), List.of(87),
                    run -> run.choosing() ? run.at() == 87 ? "93 is your own door. 92 is empty.\nMove or Brake?" : "Pick your next cell.\nMove or Brake?"
                            : run.at() == 99 ? "You need " + run.missing() + " more energy.\nPress Charge."
                            : "Last stretch. Finish the race your way.\nPress Roll.",
                    run -> run.used(POWER) ? spent() : run.used(WIN) ? good("You won in " + run.turns() + " turns.\n"
                                    + (run.turns() == Lesson.FASTEST ? "That is the fastest way." : "The fastest way takes " + Lesson.FASTEST + ". Try again?"))
                            : run.used(LOSS) && run.at() < 87 ? retry("A red sign sent you back to " + run.at() + ".\nTry again and avoid 98.") : null));

    /** Turns of the best line in the last scene; LessonTest proves it. */
    static final int FASTEST = 4;

    /** What the learner reads after a scene. Good means the choice worked; the other kind suggests another try. */
    public record Feedback(boolean good, String text) {}

    private static Feedback good(String text) { return new Feedback(true, text); }
    private static Feedback spent() { return retry("That power cost 350 energy you need on 99.\nTry again and keep it."); }
    private static Feedback retry(String text) { return new Feedback(false, text); }

    record Scene(long seed, Spot learner, Spot rival, List<Integer> used,
                 Function<Run, String> prompt, Function<Run, Feedback> judge) {}

    private final String title;
    private final String summary;
    private final List<Scene> scenes;

    Lesson(String title, String summary, Scene... scenes) {
        this.title = title;
        this.summary = summary;
        this.scenes = List.of(scenes);
    }

    public String title() { return title; }
    public String summary() { return summary; }
    public int scenes() { return scenes.size(); }
    /** The next lesson in order, or null after the last. */
    public Lesson next() { return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null; }

    public Run start(Content content, int scene) { return new Run(content, scene); }

    /** One try at one scene. */
    public final class Run {
        private final int index;
        private final Scene scene;
        private final Game game;
        private final int startEnergy;
        private final List<Action> actions = new ArrayList<>();
        private final List<GameEvent> events = new ArrayList<>();
        private Feedback feedback;

        private Run(Content content, int index) {
            this.index = index;
            scene = scenes.get(index);
            game = Game.prepared(content, new Game.Setup(Role.SCARER, scene.seed(), Rules.CLASSIC,
                    MonsterClass.DYNAMO, MonsterClass.DASHER), scene.learner(), scene.rival(), scene.used());
            startEnergy = scene.learner().energy();
        }

        public Lesson lesson() { return Lesson.this; }
        public int scene() { return index; }
        public Game game() { return game; }
        public boolean last() { return index == scenes.size() - 1; }

        /** At most two short lines: what to do now, or what happened. */
        public String text() { return feedback != null ? feedback.text() : scene.prompt().apply(this); }

        /** Null until the scene has an outcome. */
        public Feedback feedback() { return feedback; }

        /** Records an accepted action of either racer; returns the feedback once there is one. */
        public Feedback accept(Action action, Player actor, List<GameEvent> result) {
            if (actor == game.getPlayer()) actions.add(action);
            events.addAll(result);
            return feedback = scene.judge().apply(this);
        }

        /** The rival rolls and moves on; it never buys a power, so a scene always goes the same way. */
        public Action rivalAction() { return game.getChoice() != null ? Action.MOVE : Action.ROLL; }

        private Player learner() { return game.getPlayer(); }
        private String rival() { return game.getOpponent().getName(); }
        private boolean choosing() { return game.getChoice() != null && game.getCurrent() == learner(); }
        private boolean took(Action action) { return actions.contains(action); }
        private boolean answered() { return first() != null; }
        private Action first() { return actions.stream().filter(a -> a == Action.MOVE || a == Action.BRAKE).findFirst().orElse(null); }
        private boolean used(GameEvent.Kind kind) { return events.stream().anyMatch(e -> e.kind() == kind); }
        private int at() { return learner().getPosition(); }
        private int energy() { return learner().getEnergy() - startEnergy; }
        private int missing() { return learner().energyNeeded(); }
        private long turns() { return actions.stream().filter(a -> a == Action.ROLL).count(); }
    }
}
