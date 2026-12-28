package game.gui.controller;

import game.ai.Budget;
import game.ai.Coach;
import game.ai.ComputerPlayer;
import game.ai.Decision;
import game.ai.Difficulty;
import game.engine.*;
import game.engine.monsters.MonsterClass;
import game.gui.view.GameOverView;
import game.gui.view.GameView;
import game.gui.view.LearnView;
import game.gui.view.StartView;
import game.gui.view.SetupView;
import game.progress.MatchSummary;
import game.progress.Profile;
import game.progress.SavedMatch;
import game.progress.Storage;
import game.progress.Lesson;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.event.EventHandler;
import game.gui.sound.Sound;
import game.gui.Settings;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

import static game.engine.Game.Action.*;

/**
 * Connects one match to its window. The computer thinks on a background thread: the decision is
 * prepared from the live game on the JavaFX thread, computed on a private planning copy, and applied
 * back on the JavaFX thread only if this controller, its scene and the same turn are still current.
 * A restart, rematch or return to the menu cancels it, so a stale answer can never reach a new match.
 */
public final class GameController {
    /** One daemon worker for all computer decisions; a new decision only starts after the last is applied or cancelled. */
    private static final ExecutorService THINKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "computer-player");
        thread.setDaemon(true);
        return thread;
    });
    /** Minimum time a computer step stays visible, so each roll and choice can be followed. */
    static final Duration STEP = Duration.millis(650);
    /** Autosaves leave the JavaFX thread; one writer keeps them in order. */
    private static final ExecutorService SAVER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "save-match");
        thread.setDaemon(true);
        return thread;
    });

    private final Stage stage;
    private final Difficulty difficulty;
    private final ComputerPlayer computer;
    private final PauseTransition computerDelay = new PauseTransition();
    private final Game game;
    private final MatchOptions options;
    private final MatchRecord record;
    private final String matchId;
    private final long computerSeed;
    private final List<Game.Action> actions = new ArrayList<>();
    private int computerDecisions;
    private final Lesson.Run lesson;
    private final boolean practice;
    private final int restoredActions;
    /** The match most recently put on screen; read only by the desktop check drivers in docs. */
    static volatile GameController shown;
    private boolean paused;
    private final GameView view;
    private Decision thinking;
    private boolean closed;
    private final EventHandler<WindowEvent> hidden = event -> leave();

    /** A null difficulty means local two-player. */
    public static void start(Stage stage, Role side, Difficulty difficulty) {
        start(stage, side, difficulty, null);
    }

    public static void start(Stage stage, Role side, Difficulty difficulty, MonsterClass selectedClass) {
        start(stage, new MatchOptions(side, selectedClass, null, difficulty, false));
    }

    public static boolean start(Stage stage, MatchOptions options) {
        try {
            var setup = options.setup(ThreadLocalRandom.current().nextLong());
            new GameController(stage, new Game(Content.load(), setup), options, ThreadLocalRandom.current().nextLong());
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            showError(stage, "Cannot start the match", "Failed to load game data:\n" + ex.getMessage());
            return false;
        }
    }

    /** Continues the saved match, or explains on the Home screen why it cannot. */
    public static boolean resume(Stage stage) {
        SavedMatch.Slot slot = SavedMatch.load();
        if (!slot.available()) {
            showError(stage, "Cannot continue", "No match to continue.\n" + slot.message());
            return false;
        }
        SavedMatch saved = slot.match();
        try {
            SavedMatch.Restored restored = saved.restore(Content.load());
            MatchOptions options = new MatchOptions(saved.team(), saved.hero(), saved.rival(),
                    saved.difficulty() == null ? null : Difficulty.valueOf(saved.difficulty()), saved.rivalOpens(),
                    saved.setup().rules(), saved.firstName(), saved.secondName());
            if (!options.setup(saved.setup().seed()).equals(saved.setup()))
                throw new IllegalStateException("the seats do not match the saved setup");
            new GameController(stage, restored.game(), options, saved.computerSeed(), saved.id(), saved.actions(),
                    saved.computerDecisions(), MatchRecord.restored(restored.events(), saved.elapsedMillis()), null, false);
            return true;
        } catch (IOException | RuntimeException failure) {
            showError(stage, "Cannot continue", "This saved match cannot be continued: " + failure.getMessage()
                    + "\nThe file was left untouched at " + SavedMatch.file() + ".");
            return false;
        }
    }

    /** Opens one scene of a mini lesson. */
    public static boolean lesson(Stage stage, Lesson lesson, int scene) {
        try {
            Lesson.Run run = lesson.start(Content.load(), scene);
            Game game = run.game();
            var options = new MatchOptions(Role.SCARER, game.getPlayer().getMonster().type(),
                    game.getOpponent().getMonster().type(), Difficulty.EASY, false, game.getRules(), "", "");
            new GameController(stage, game, options, 0, UUID.randomUUID().toString(), List.of(), 0,
                    new MatchRecord(), run, false);
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            showError(stage, "Cannot open the lesson", "Failed to load game data:\n" + ex.getMessage());
            return false;
        }
    }

    /** The optional match after the lessons: a real Quick Match against Easy with hints, never counted or saved. */
    public static boolean practice(Stage stage) {
        try {
            var options = new MatchOptions(Role.SCARER, MonsterClass.DYNAMO, null, Difficulty.EASY, false, Rules.QUICK, "", "");
            var game = new Game(Content.load(), options.setup(ThreadLocalRandom.current().nextLong()));
            practice(stage, game, options, ThreadLocalRandom.current().nextLong());
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            showError(stage, "Cannot start the practice match", "Failed to load game data:\n" + ex.getMessage());
            return false;
        }
    }

    static GameController practice(Stage stage, Game game, MatchOptions options, long computerSeed) {
        return new GameController(stage, game, options, computerSeed, UUID.randomUUID().toString(), List.of(), 0,
                new MatchRecord(), null, true);
    }

    GameController(Stage stage, Game game, Difficulty difficulty) {
        this(stage, game, difficulty, ThreadLocalRandom.current().nextLong());
    }

    /** The computer's decision seed is independent of the match seed. */
    GameController(Stage stage, Game game, Difficulty difficulty, long computerSeed) {
        this(stage, game, new MatchOptions(game.getPlayer().getOriginalRole(), null, null, difficulty, false, game.getRules(), "", ""), computerSeed);
    }

    GameController(Stage stage, Game game, MatchOptions options, long computerSeed) {
        this(stage, game, options, computerSeed, UUID.randomUUID().toString(), List.of(), 0, new MatchRecord(), null, false);
    }

    private GameController(Stage stage, Game game, MatchOptions options, long computerSeed, String matchId,
                           List<Game.Action> history, int decisions, MatchRecord record, Lesson.Run lesson, boolean practice) {
        this.options = options;
        this.stage = stage;
        this.matchId = matchId;
        this.computerSeed = computerSeed;
        this.record = record;
        this.lesson = lesson;
        this.practice = practice;
        this.difficulty = options.difficulty();
        this.computer = difficulty == null || lesson != null ? null
                : ComputerPlayer.create(difficulty, computerSeed, Budget.INTERACTIVE);
        if (computer != null) computer.skip(decisions);
        computerDecisions = decisions;
        actions.addAll(history);
        restoredActions = history.size();
        this.game = game;
        view = new GameView(this, game, record);
        view.show(stage);
        shown = this;
        stage.addEventHandler(WindowEvent.WINDOW_HIDDEN, hidden);
        Sound.PLAYER.silenceEffects();
        Sound.PLAYER.match(true);
        refresh();
    }

    public String seatName(Player seat) {
        if (lesson != null) return seat == firstSeat() ? "You" : "Rival";
        return options.seat(seat == firstSeat());
    }

    /** The lesson scene on screen, or null in a match. */
    public Lesson.Run lesson() { return lesson; }

    /** True in the practice match: hints are offered, and nothing is saved or counted. */
    public boolean practice() { return practice; }

    /** True when this match was continued from a save. */
    public boolean restored() { return restoredActions > 0; }

    public Player firstSeat() {
        return options.rivalOpens() ? game.getOpponent() : game.getPlayer();
    }

    public Player secondSeat() {
        return options.rivalOpens() ? game.getPlayer() : game.getOpponent();
    }

    public boolean isComputerTurn() {
        return (computer != null || lesson != null) && game.getCurrent() == secondSeat() && game.getWinner() == null;
    }

    /** The computer difficulty, or null in local two-player. */
    public Difficulty getDifficulty() { return difficulty; }

    /** True while this controller's match is the one on screen. */
    private boolean current() { return !closed && stage.isShowing() && view.isShowing(); }

    /** Enables the human's legal actions, or starts the computer's next single command. */
    private void refresh() {
        view.refresh();
        if (isComputerTurn() && !lessonOver()) think();
    }

    private void think() {
        if (lesson != null) {
            Game.Command scripted = game.command(lesson.rivalAction());
            computerDelay.setDuration(STEP.multiply(1.6).divide(Math.max(1, Settings.CURRENT.pace.rate)));
            computerDelay.setOnFinished(event -> {
                if (!current() || game.getTurnNumber() != scripted.turn()) return;
                computerDelay.setOnFinished(null);
                apply(scripted);
            });
            if (!paused) computerDelay.playFromStart();
            return;
        }
        Decision decision = computer.prepare(game);   // copies the visible state on the JavaFX thread
        Game.Command template = game.command(ROLL);
        computerDelay.setOnFinished(null);
        thinking = decision;
        long started = System.nanoTime();
        CompletableFuture.supplyAsync(decision::decide, THINKER)
                .exceptionally(failure -> {
                    // A failed decision must not stall the match: report it and fall back to a legal move.
                    System.err.println("Computer decision failed, using the fallback move: " + failure);
                    return null;
                })
                .thenAccept(action -> Platform.runLater(() -> {
                    if (thinking != decision || decision.isCancelled() || closed) return;
                    Game.Command command = new Game.Command(template.actor(), template.turn(),
                            action == null ? Decision.fallback(game) : action);
                    Duration delay = STEP.divide(Math.max(1, Settings.CURRENT.pace.rate));
                    Duration left = delay.subtract(Duration.millis((System.nanoTime() - started) / 1e6));
                    computerDelay.setDuration(left.greaterThan(Duration.ZERO) ? left : Duration.ONE);
                    computerDelay.setOnFinished(event -> {
                        if (thinking != decision || !current()) return;
                        thinking = null;
                        computerDecisions++;
                        apply(command);
                    });
                    if (!paused) computerDelay.playFromStart();
                }));
    }

    /** Retain an in-flight decision and its remaining presentation delay across a pause. */
    public void pause() {
        if (paused || !current()) return;
        paused = true;
        record.stopClock();
        computerDelay.pause();
        view.pauseEffects();
    }

    public void resume() {
        if (!paused || !current()) return;
        paused = false;
        record.resumeClock();
        view.resumeEffects();
        if ((thinking != null || lesson != null) && computerDelay.getOnFinished() != null) computerDelay.play();
    }

    /**
     * Leaves this match for another screen or because the window closed. The engine has already accepted a command
     * whose animation is still playing, so its result is kept as if the animation had ended: a finished match is
     * counted and any other move is saved. The next screen then reads what was really stored.
     */
    private void leave() {
        boolean unsettled = !closed && view.resolving();
        close();
        if (!unsettled || lesson != null || practice) return;
        if (game.getWinner() != null) finish();
        else autosave();
        flushSaves();
    }

    /** Stops any pending computer work for this match; its answer will be discarded. */
    private void close() {
        if (closed) return;
        closed = true;
        stage.removeEventHandler(WindowEvent.WINDOW_HIDDEN, hidden);
        view.cancelEffects();
        Sound.PLAYER.silenceEffects();
        Sound.PLAYER.match(false);
        computerDelay.stop();
        if (thinking != null) thinking.cancel();
        thinking = null;
    }

    public void handlePlayCard() { human(PLAY_CARD); }
    public void handleTrade() { human(TRADE_CARD); }
    public void handleUsePowerup() { human(POWER); }
    public void handleRollDice() { human(ROLL); }
    public void handleMove() { human(MOVE); }
    public void handleBrake() { human(BRAKE); }

    private void human(Game.Action action) {
        if (paused || view.resolving() || isComputerTurn() || !current()) return;
        if (lessonOver() || !game.can(action)) return;
        // Judged before the move, on what the player could see then.
        String advice = practice && Settings.CURRENT.practiceHints ? Coach.costly(game, action) : null;
        apply(game.command(action));
        if (practice) view.coach(advice);
    }

    private boolean lessonOver() { return lesson != null && lesson.feedback() != null; }

    /** The practice match hint, when the player asks for it. */
    public void handleHint() {
        if (!practice || !Settings.CURRENT.practiceHints || paused || view.resolving() || isComputerTurn() || !current()) return;
        view.coach(Coach.hint(game));
    }

    /** Plays the same scene again from its start. */
    public void retryScene() { leaveFor(() -> lesson(stage, lesson.lesson(), lesson.scene())); }

    /** The next scene, the next lesson, or back to the lesson list after the last one. */
    public void nextScene() {
        if (!lesson.last()) leaveFor(() -> lesson(stage, lesson.lesson(), lesson.scene() + 1));
        else skipLesson();
    }

    public void skipLesson() {
        Lesson next = lesson.lesson().next();
        if (next == null) lessons();
        else leaveFor(() -> lesson(stage, next, 0));
    }

    public void lessons() { leaveFor(() -> LearnView.open(stage)); }

    private void leaveFor(Runnable screen) {
        close();
        screen.run();
    }

    void apply(Game.Command command) {
        Game.Result result = game.submit(command);
        if (!result.accepted()) {
            showError(stage, "Action not allowed", result.rejection().name().replace('_', ' '));
            return;
        }
        actions.add(command.action());
        record.record(result.events());
        if (lesson != null) lesson.accept(command.action(), command.actor(), result.events());
        view.play(result, this::settled);
    }

    /** Saving is offered in normal matches; lessons and practice never replace a saved match. */
    public boolean canSave() { return lesson == null && !practice && game.getWinner() == null; }

    /**
     * The match as it stands after the last accepted command. A computer answer still being thought
     * about is not part of it: the restored computer prepares the same decision again.
     */
    SavedMatch snapshot() {
        var setup = options.setup(game.getSeed());
        return new SavedMatch(matchId, System.currentTimeMillis(), setup, options.team(), options.hero(),
                options.rival(), difficulty == null ? null : difficulty.name(), options.rivalOpens(),
                options.firstName(), options.secondName(), computerSeed, computerDecisions,
                record.playedMillis(), actions, game.state());
    }

    /** Saves from the pause menu. Returns a sentence for the player. */
    public String save() {
        if (!canSave()) return "Lessons and practice are not saved.";
        try {
            Path kept = snapshot().save();
            UNSAVED.set(false);
            return "Saved at turn " + game.getTurnNumber() + ". Continue from Home."
                    + (kept == null ? "" : " An older unreadable save was kept as " + kept.getFileName() + ".");
        } catch (IOException | RuntimeException failure) {
            System.err.println("Could not save the match: " + failure);
            UNSAVED.set(true);
            return "Not saved. " + Storage.unwritable();
        }
    }

    /** True while the last save failed. Changed only on the JavaFX thread; the match screen shows it. */
    private static final ReadOnlyBooleanWrapper UNSAVED = new ReadOnlyBooleanWrapper();

    public static ReadOnlyBooleanProperty unsaved() { return UNSAVED.getReadOnlyProperty(); }

    /** The newest autosave not yet written; older pending ones are superseded rather than queued. */
    private static final java.util.concurrent.atomic.AtomicReference<SavedMatch> PENDING =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Autosave after each settled command, off the JavaFX thread. A durable write can take longer than a
     * fast turn with reduced motion, so only the newest snapshot waits: the queue never grows with play speed.
     */
    private void autosave() {
        if (!canSave()) return;
        if (PENDING.getAndSet(snapshot()) == null) SAVER.execute(GameController::writePending);
    }

    private static void writePending() {
        SavedMatch state = PENDING.getAndSet(null);
        if (state == null) return;
        boolean stored = false;
        try {
            state.save();
            stored = true;
        } catch (IOException | RuntimeException failure) {
            System.err.println("Autosave failed: " + failure);
        }
        boolean failed = !stored;
        Platform.runLater(() -> UNSAVED.set(failed));
    }

    boolean resolving() { return view.resolving(); }
    /** The events shown so far; read by the desktop check drivers in docs. */
    MatchRecord record() { return record; }
    Game game() { return game; }

    private void settled() {
        if (!current()) return;
        if (lessonOver()) {
            if (lesson.last()) Settings.CURRENT.finished(lesson.lesson());
            if (lesson.feedback().good()) Sound.PLAYER.cue(Sound.Cue.VICTORY);
            view.refresh();
            return;
        }
        if (game.getWinner() != null) {
            record.stopClock();
            close();
            new GameOverView(stage, game, record, this, practice ? null : finish());
            return;
        }
        autosave();
        refresh();
    }

    /**
     * Records the finished match once and retires its save. The match id makes a second results
     * screen, a reload or an old copy of the same match count nothing. If the result could not be
     * written, the save stays, so the match can still be finished and counted later.
     */
    private Profile.Outcome finish() {
        Settings.CURRENT.firstMatchDone = true;
        Settings.CURRENT.save();
        Profile.Outcome outcome = Profile.add(MatchSummary.of(matchId, System.currentTimeMillis(), game, record.events(),
                firstSeat(), difficulty == null ? null : difficulty.name(), record.playedMillis()));
        if (outcome == Profile.Outcome.NOT_STORED) return outcome;
        String finished = matchId;   // the task must not keep this controller and its screen alive
        SAVER.execute(() -> {
            SavedMatch.Slot slot = SavedMatch.load();
            try {
                if (slot.available() && slot.match().id().equals(finished)) Storage.retire(SavedMatch.file());
            } catch (IOException failure) {
                System.err.println("Could not retire the finished save: " + failure.getMessage());
            }
        });
        return outcome;
    }

    /** Waits for queued saves, for tests and shutdown. */
    public static void flushSaves() {
        try {
            SAVER.submit(() -> { }).get(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception interrupted) {
            if (interrupted instanceof InterruptedException) Thread.currentThread().interrupt();
        }
    }

    public void restartGame() {
        if (lesson != null) {
            retryScene();
            return;
        }
        if (practice) {
            leaveFor(() -> practice(stage));
            return;
        }
        if (start(stage, options.current())) {
            leave();
            Sound.PLAYER.match(true);
        }
    }

    public void changeSetup() {
        leave();
        new SetupView(stage, lesson != null || practice ? MatchOptions.defaults() : options.current());
    }

    public void returnToMenu() {
        leave();
        new StartView(stage);
    }

    private static void showError(Stage stage, String title, String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(stage);
        alert.showAndWait();
    }
}
