package game.gui.controller;

import game.ai.Budget;
import game.ai.ComputerPlayer;
import game.ai.Decision;
import game.ai.Difficulty;
import game.engine.*;
import game.engine.monsters.MonsterClass;
import game.gui.view.GameOverView;
import game.gui.view.GameView;
import game.gui.view.ProgressViews;
import game.gui.view.StartView;
import game.gui.view.SetupView;
import game.progress.MatchSummary;
import game.progress.Profile;
import game.progress.SavedMatch;
import game.progress.Storage;
import game.progress.Tutorial;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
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
    private final Tutorial tutorial;
    private final int restoredActions;
    /** The match most recently put on screen; read only by the desktop check drivers in docs. */
    static volatile GameController shown;
    private boolean paused;
    private final GameView view;
    private Decision thinking;
    private boolean closed;
    private final EventHandler<WindowEvent> hidden = event -> close();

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
            showError(stage, "Failed to load game data:\n" + ex.getMessage());
            return false;
        }
    }

    /** Continues the saved match, or explains on the Home screen why it cannot. */
    public static boolean resume(Stage stage) {
        SavedMatch.Slot slot = SavedMatch.load();
        if (!slot.available()) {
            showError(stage, "No match to continue.\n" + slot.message());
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
                    saved.computerDecisions(), MatchRecord.restored(restored.events(), saved.elapsedMillis()), null);
            return true;
        } catch (IOException | RuntimeException failure) {
            showError(stage, "This saved match cannot be continued: " + failure.getMessage()
                    + "\nThe file was left untouched at " + SavedMatch.file() + ".");
            return false;
        }
    }

    /** Starts the guided first match. */
    public static boolean tutorial(Stage stage) {
        try {
            Game game = new Game(Content.load(), Tutorial.setup());
            var options = new MatchOptions(Role.SCARER, game.getPlayer().getMonster().type(),
                    game.getOpponent().getMonster().type(), Difficulty.EASY, false, Tutorial.setup().rules(), "", "");
            new GameController(stage, game, options, 0, UUID.randomUUID().toString(), List.of(), 0,
                    new MatchRecord(), new Tutorial(game));
            if (Settings.CURRENT.tutorial != Settings.Tutorial.DONE) Settings.CURRENT.tutorial = Settings.Tutorial.STARTED;
            Settings.CURRENT.save();
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            showError(stage, "Failed to load game data:\n" + ex.getMessage());
            return false;
        }
    }

    GameController(Stage stage, Game game, Difficulty difficulty) {
        this(stage, game, difficulty, ThreadLocalRandom.current().nextLong());
    }

    /** The computer's decision seed is independent of the match seed. */
    GameController(Stage stage, Game game, Difficulty difficulty, long computerSeed) {
        this(stage, game, new MatchOptions(game.getPlayer().getOriginalRole(), null, null, difficulty, false, game.getRules(), "", ""), computerSeed);
    }

    GameController(Stage stage, Game game, MatchOptions options, long computerSeed) {
        this(stage, game, options, computerSeed, UUID.randomUUID().toString(), List.of(), 0, new MatchRecord(), null);
    }

    private GameController(Stage stage, Game game, MatchOptions options, long computerSeed, String matchId,
                           List<Game.Action> history, int decisions, MatchRecord record, Tutorial tutorial) {
        this.options = options;
        this.stage = stage;
        this.matchId = matchId;
        this.computerSeed = computerSeed;
        this.record = record;
        this.tutorial = tutorial;
        this.difficulty = options.difficulty();
        this.computer = difficulty == null || tutorial != null ? null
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
        if (tutorial != null) return seat == firstSeat() ? "You" : "Practice rival";
        return options.seat(seat == firstSeat());
    }

    /** The guided match, or null in a normal match. */
    public Tutorial tutorial() { return tutorial; }

    /** True when this match was continued from a save. */
    public boolean restored() { return restoredActions > 0; }

    public Player firstSeat() {
        return options.rivalOpens() ? game.getOpponent() : game.getPlayer();
    }

    public Player secondSeat() {
        return options.rivalOpens() ? game.getPlayer() : game.getOpponent();
    }

    public boolean isComputerTurn() {
        return (computer != null || tutorial != null) && game.getCurrent() == secondSeat() && game.getWinner() == null;
    }

    /** The computer difficulty, or null in local two-player. */
    public Difficulty getDifficulty() { return difficulty; }

    /** True while this controller's match is the one on screen. */
    private boolean current() { return !closed && stage.isShowing() && view.isShowing(); }

    /** Enables the human's legal actions, or starts the computer's next single command. */
    private void refresh() {
        view.refresh();
        if (isComputerTurn()) think();
    }

    private void think() {
        if (tutorial != null) {
            Game.Command scripted = game.command(tutorial.expected());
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
        if ((thinking != null || tutorial != null) && computerDelay.getOnFinished() != null) computerDelay.play();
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
        if (tutorial != null && action != tutorial.expected()) {
            view.nudge();
            return;
        }
        if (!game.can(action)) return;
        apply(game.command(action));
    }

    private void apply(Game.Command command) {
        Game.Result result = game.submit(command);
        if (!result.accepted()) {
            showError(stage, result.rejection().name().replace('_', ' '));
            return;
        }
        actions.add(command.action());
        record.record(result.events());
        if (tutorial != null) {
            view.teach(tutorial.accept(result.events()));
            if (tutorial.taught().size() > Settings.CURRENT.tutorialLessons) {
                Settings.CURRENT.tutorialLessons = tutorial.taught().size();
                Settings.CURRENT.save();
            }
        }
        view.play(result, this::settled);
    }

    /** Saving is offered in normal matches; the guided match restarts instead. */
    public boolean canSave() { return tutorial == null && game.getWinner() == null; }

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
        if (!canSave()) return "The guided match is not saved. Replay it any time from How to play.";
        try {
            Path kept = snapshot().save();
            return "Saved at turn " + game.getTurnNumber() + ". Continue from Home."
                    + (kept == null ? "" : " An older unreadable save was kept as " + kept.getFileName() + ".");
        } catch (IOException | RuntimeException failure) {
            return "Could not save: " + failure.getMessage();
        }
    }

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
        try {
            state.save();
        } catch (IOException | RuntimeException failure) {
            System.err.println("Autosave failed: " + failure.getMessage());
        }
    }

    boolean resolving() { return view.resolving(); }
    /** The events shown so far; read by the desktop check drivers in docs. */
    MatchRecord record() { return record; }
    Game game() { return game; }

    private void settled() {
        if (!current()) return;
        if (game.getWinner() != null) {
            record.stopClock();
            close();
            if (tutorial != null) {
                Settings.CURRENT.tutorial = Settings.Tutorial.DONE;
                Settings.CURRENT.tutorialLessons = Tutorial.Topic.values().length;
                Settings.CURRENT.save();
                ProgressViews.tutorialComplete(stage, tutorial);
                return;
            }
            new GameOverView(stage, game, record, this, finish());
            return;
        }
        autosave();
        refresh();
    }

    /**
     * Records the finished match once and retires its save. The match id makes a second results
     * screen, a reload or an old copy of the same match count nothing.
     */
    private Profile.Outcome finish() {
        String finished = matchId;   // the task must not keep this controller and its screen alive
        SAVER.execute(() -> {
            SavedMatch.Slot slot = SavedMatch.load();
            try {
                if (slot.available() && slot.match().id().equals(finished)) Storage.retire(SavedMatch.file());
            } catch (IOException failure) {
                System.err.println("Could not retire the finished save: " + failure.getMessage());
            }
        });
        Settings.CURRENT.firstMatchDone = true;
        Settings.CURRENT.save();
        Profile profile = Profile.load();
        var summary = MatchSummary.of(matchId, System.currentTimeMillis(), game, record.events(), firstSeat(),
                difficulty == null ? null : difficulty.name(), record.playedMillis());
        Profile.Outcome outcome = profile.record(summary);
        if (outcome.counted()) {
            try {
                profile.save();
            } catch (IOException failure) {
                System.err.println("Could not save statistics: " + failure.getMessage());
            }
        }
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
        if (tutorial != null) {
            close();
            tutorial(stage);
            return;
        }
        if (start(stage, options.current())) {
            close();
            Sound.PLAYER.match(true);
        }
    }

    public void changeSetup() {
        close();
        new SetupView(stage, tutorial != null ? MatchOptions.defaults() : options.current());
    }

    /** Leaves the guided match and remembers that the player chose to skip it. */
    public void skipTutorial() {
        if (Settings.CURRENT.tutorial != Settings.Tutorial.DONE) Settings.CURRENT.tutorial = Settings.Tutorial.SKIPPED;
        Settings.CURRENT.save();
        returnToMenu();
    }

    public void returnToMenu() {
        close();
        new StartView(stage);
    }

    private static void showError(Stage stage, String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("Action Not Allowed");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(stage);
        alert.showAndWait();
    }
}
