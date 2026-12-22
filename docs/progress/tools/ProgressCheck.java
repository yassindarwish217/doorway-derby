package game.gui.controller;

import game.engine.Game;
import game.gui.Main;
import game.gui.Settings;
import game.progress.Profile;
import game.progress.SavedMatch;
import game.progress.Storage;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Native JavaFX walk through Goal 09, in separate processes so that "relaunch" is real:
 * <ol>
 *   <li>{@code first}: fresh profile, Home without Continue, How to play and its details, one mini
 *       lesson out of order with a wrong key and a pause, then a Classic match against Medium that is
 *       saved from the pause menu and left with Save &amp; Home and Quit.</li>
 *   <li>{@code second}: a new process continues the save, checks the restored state, plays to the
 *       end, and visits results, statistics, achievements, settings, legend, help and larger text.</li>
 *   <li>{@code third}: damaged save, statistics and preference files on another launch.</li>
 * </ol>
 * Run with {@code -Ddoorwayderby.home=<folder>} so the player's real profile is never touched.
 */
public final class ProgressCheck extends Application {
    private Stage stage;
    private File output;

    private void fx(Runnable action) throws Exception {
        var task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }

    private <T> T on(java.util.concurrent.Callable<T> read) throws Exception {
        var task = new FutureTask<>(read);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }

    private void await(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 1500; i++) {
            FutureTask<Boolean> test = new FutureTask<>(condition::getAsBoolean);
            Platform.runLater(test);
            if (test.get(10, TimeUnit.SECONDS)) return;
            Thread.sleep(25);
        }
        throw new AssertionError("Timeout");
    }

    private Parent root() { return stage.getScene().getRoot(); }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        System.out.println("  ok  " + message);
    }

    private ButtonBase control(String name) {
        return root().lookupAll("*").stream().filter(n -> n instanceof ButtonBase b && name.equals(b.getText()))
                .map(ButtonBase.class::cast).filter(n -> !n.isDisabled()).findFirst()
                .orElseThrow(() -> new AssertionError("No enabled control " + name));
    }

    private boolean has(String name) {
        return root().lookupAll("*").stream().anyMatch(n -> n instanceof ButtonBase b && name.equals(b.getText()));
    }

    private String text(String id) {
        Node node = root().lookup("#" + id);
        if (node instanceof Labeled labeled) return labeled.getText();
        throw new AssertionError("No label #" + id);
    }

    private boolean visibleText(String fragment) {
        return root().lookupAll("*").stream().anyMatch(n -> n instanceof Labeled l && l.getText() != null
                && l.getText().contains(fragment) && n.isVisible());
    }

    private void click(String name) { control(name).fire(); }

    private void key(KeyCode code) {
        Node target = stage.getScene().getFocusOwner();
        if (target == null || target.getScene() == null) target = root();
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
        root().fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false));
    }

    private static boolean scrolled(Node node) {
        for (Node p = node.getParent(); p != null; p = p.getParent()) if (p instanceof ScrollPane) return true;
        return false;
    }

    private void capture(String name, int w, int h, int scale) {
        var root = root();
        root.resize(w, h);
        root.applyCss();
        root.layout();
        var params = new SnapshotParameters();
        params.setTransform(new Scale(scale, scale));
        params.setViewport(new javafx.geometry.Rectangle2D(0, 0, w * scale, h * scale));
        var image = root.snapshot(params, null);
        BufferedImage png = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h * scale; y++)
            for (int x = 0; x < w * scale; x++) png.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        try {
            ImageIO.write(png, "png", new File(output, name + ".png"));
        } catch (Exception error) { throw new AssertionError(error); }
        for (Node n : root.lookupAll("*")) {
            if (!(n instanceof ButtonBase || n.getStyleClass().contains("tile")) || !n.isVisible() || scrolled(n)) continue;
            if (n.getParent() != null && n.getParent().getId() != null && n.getParent().getId().equals("legend")) continue;
            Bounds b = n.localToScene(n.getLayoutBounds());
            if (b.getMinX() < -1 || b.getMinY() < -1 || b.getMaxY() > h + 1 || b.getMaxX() > w + 1)
                throw new AssertionError(name + ": outside window " + n + " " + b);
        }
        System.out.println("  capture " + name + " " + w + "x" + h + " @" + scale);
        root.resize(stage.getScene().getWidth(), stage.getScene().getHeight());
        root.layout();
    }

    private void sizes(String name) {
        capture(name, 1280, 720, 1);
        capture(name + "-1366", 1366, 768, 1);
        capture(name + "-1440", 1440, 900, 1);
        capture(name + "-1920", 1920, 1080, 1);
    }

    private GameController controller() { return GameController.shown; }

    private static KeyCode keyFor(Game.Action action) {
        return switch (action) {
            case POWER -> KeyCode.P;
            case ROLL -> KeyCode.R;
            case MOVE -> KeyCode.M;
            case BRAKE -> KeyCode.B;
            case PLAY_CARD, TRADE_CARD -> KeyCode.T;
        };
    }

    // ---------------------------------------------------------------- first launch

    private void first() throws Exception {
        fx(() -> {
            check(control("Play") != null, "Home shows Play");
            check(has("Continue") && root().lookup("#continue").isDisabled(), "Continue is disabled on a fresh profile");
            check(text("continue-note").contains("saves after every turn"), "Home explains why Continue is unavailable");
            check(has("Learn to Play"), "Home offers Learn to Play");
            sizes("home-first");
            click("How to play");
            capture("help", 1280, 720, 1);
            check(has("Learn to Play") && has("More details"), "How to play offers the lessons and the full rules");
            click("More details");
            click("Board legend");
            sizes("legend");
            click("Back");
            click("Back");
            click("Learn to Play");
            capture("learn", 1280, 720, 1);
            ((javafx.scene.control.ButtonBase) root().lookup("#lesson-DOORS")).fire();
        });
        await(() -> controller() != null && controller().lesson() != null && !controller().resolving());
        fx(() -> {
            check(root().lookup("#coach") != null, "the lesson strip is shown");
            capture("lesson-start", 1280, 720, 1);
            capture("lesson-compact", 1080, 612, 1);
            key(KeyCode.M);
            check(controller().game().getLastDiceRoll() == 0, "Move before the roll changes nothing");
            key(KeyCode.ESCAPE);
            check(visibleText("Lesson paused"), "a lesson pauses");
            click("Resume");
        });
        for (KeyCode code : new KeyCode[]{KeyCode.R, KeyCode.M, KeyCode.N, KeyCode.R, KeyCode.B}) {
            await(() -> !controller().resolving() && !(code != KeyCode.N && controller().isComputerTurn()));
            fx(() -> key(code));
        }
        await(() -> Settings.CURRENT.lessons.contains(game.progress.Lesson.DOORS));
        await(() -> !controller().resolving());
        fx(() -> {
            check(Settings.CURRENT.lessons.size() == 1, "a lesson played out of order is stored on its own");
            check(Profile.load().played() == 0, "lessons are not counted in statistics");
            key(KeyCode.ESCAPE);
            click("Home");
            check(has("Learn to Play"), "Learn to Play stays on Home");
            click("Play");
            check(root().lookup("#replace-note") == null, "no replacement warning without a save");
            click("Mode rules");
            capture("mode-rules", 1280, 720, 1);
            click("Back");
            click("Start match");
        });
        await(() -> controller() != null && controller().lesson() == null);
        check(on(() -> visibleText("First match?")), "first-match tips are shown");
        fx(() -> {
            capture("first-match-tips", 1280, 720, 1);
            capture("first-match-compact", 1080, 612, 1);
        });
        playCommands(18);
        await(() -> !controller().resolving() && !controller().isComputerTurn());
        fx(() -> {
            key(KeyCode.L);
            capture("match-legend", 1280, 720, 1);
            key(KeyCode.ESCAPE);
            key(KeyCode.ESCAPE);
            click("Save match");
            check(text("save-status").startsWith("Saved at turn"), "pause menu saves");
            capture("pause-saved", 1280, 720, 1);
        });
        Map<String, String> before = on(() -> controller().game().state());
        var slot = SavedMatch.load();
        check(slot.available() && slot.match().state().equals(before), "the file holds the paused state exactly");
        Files.writeString(Path.of(output.getPath(), "saved-state.txt"), before.toString());
        fx(() -> {
            click("Home");
            check(!root().lookup("#continue").isDisabled(), "Continue is available after saving");
            check(text("continue-note").startsWith("Classic"), "Continue names the saved match");
            sizes("home-continue");
            click("Play");
            check(root().lookup("#replace-note") != null, "setup warns before replacing the save");
            capture("setup-warning", 1280, 720, 1);
            click("Home");
            click("Exit");
        });
    }

    /** Plays the human seat with a simple rule: move on a choice, otherwise roll. */
    private void playCommands(int commands) throws Exception {
        for (int i = 0; i < commands; i++) {
            await(() -> controller().game().getWinner() != null || (!controller().resolving() && !controller().isComputerTurn()));
            if (on(() -> controller().game().getWinner() != null)) return;
            boolean choice = on(() -> controller().game().getChoice() != null);
            fx(() -> key(choice ? KeyCode.M : KeyCode.R));
        }
    }

    // ---------------------------------------------------------------- second launch

    private void second() throws Exception {
        String saved = Files.readString(Path.of(output.getPath(), "saved-state.txt"));
        fx(() -> {
            check(!root().lookup("#continue").isDisabled(), "a new process still offers Continue");
            click("Continue");
        });
        await(() -> controller() != null && controller().restored());
        fx(() -> {
            check(controller().game().state().toString().equals(saved), "relaunch restores the identical state");
            check(visibleText("Match restored at turn"), "the board says the match was restored");
            capture("restored", 1280, 720, 1);
        });
        int actionsBefore = SavedMatch.load().match().actions().size();
        playCommands(1);
        await(() -> !controller().resolving());
        GameController.flushSaves();
        Thread.sleep(300);
        GameController.flushSaves();
        int after = SavedMatch.load().match().actions().size();
        check(after > actionsBefore, "autosave follows the resumed match (" + actionsBefore + " -> " + after + ")");
        playCommands(800);
        await(() -> visibleText("Play again"));
        fx(() -> {
            check(root().lookup("#rewards") != null, "results show statistics and unlocks");
            sizes("results");
        });
        GameController.flushSaves();
        Thread.sleep(200);
        GameController.flushSaves();
        check(!SavedMatch.load().available(), "a finished match leaves nothing to continue");
        check(Files.exists(SavedMatch.file().resolveSibling("match.save.finished")), "the finished save is kept aside, not deleted");
        Profile profile = Profile.load();
        check(profile.played() == 1, "the match was counted once");
        check(profile.unlocked().size() > 0 || !profile.history().get(0).won(), "a win unlocks an achievement");
        fx(() -> {
            click("Home");
            click("Statistics");
            sizes("statistics");
            click("Back");
            click("Achievements");
            sizes("achievements");
            click("Back");
            click("Settings");
            sizes("settings");
            ((CheckBox) root().lookupAll(".check-box").stream().filter(n -> ((CheckBox) n).getText().equals("Larger text"))
                    .findFirst().orElseThrow()).fire();
            check(Settings.CURRENT.largeText, "larger text is stored");
            capture("settings-large", 1280, 720, 1);
            click("Back");
            capture("home-large", 1280, 720, 1);
            click("Statistics");
            capture("statistics-large", 1280, 720, 1);
            click("Back");
            click("Settings");
            ((CheckBox) root().lookupAll(".check-box").stream().filter(n -> ((CheckBox) n).getText().equals("Larger text"))
                    .findFirst().orElseThrow()).fire();
            click("Back");
            click("Play");
            click("Start match");
        });
        await(() -> controller() != null && !controller().resolving());
        fx(() -> check(!visibleText("First match?"), "tips step back after the first finished match"));
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("Home");
        });
        // Second results screen for the same match id cannot count twice: verified in ProfileTest.
        Settings.CURRENT.finish();
        fx(() -> click("Exit"));
    }

    // ---------------------------------------------------------------- third launch

    private void third() throws Exception {
        fx(() -> {
            check(root().lookup("#continue").isDisabled(), "a damaged save disables Continue");
            check(text("continue-note").contains("damaged"), "Home explains the damaged save");
            check(visibleText("Preferences could not be read"), "Home reports reset preferences");
            capture("home-damaged", 1280, 720, 1);
            click("Statistics");
            capture("statistics-recovered", 1280, 720, 1);
            check(visibleText("restored the previous copy") || visibleText("start fresh"), "statistics explain recovery");
            click("Back");
            click("Exit");
        });
    }

    private void run() throws Exception {
        var phase = getParameters().getRaw().get(1);
        switch (phase) {
            case "first" -> first();
            case "second" -> second();
            case "third" -> third();
            default -> throw new IllegalArgumentException(phase);
        }
        System.out.println("PASS " + phase);
    }

    @Override public void start(Stage stage) {
        this.stage = stage;
        output = new File(getParameters().getRaw().get(0));
        output.mkdirs();
        Settings.CURRENT.reduced = true;
        Settings.CURRENT.muted = true;
        Settings.CURRENT.pace = Settings.Pace.EXPRESS;
        new Main().start(stage);
        Thread worker = new Thread(() -> {
            try {
                run();
                Platform.exit();
            } catch (Throwable failure) {
                failure.printStackTrace();
                System.exit(1);
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    public static void main(String[] args) { launch(args); }
}
