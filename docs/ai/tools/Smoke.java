package game.gui.controller;

import game.ai.ComputerPlayer;
import game.ai.Difficulty;
import game.engine.*;
import game.gui.Main;
import game.gui.view.StartView;
import javafx.application.*;
import javafx.geometry.Bounds;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.stage.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/**
 * Goal 04 native smoke test for the computer opponents. Run in a desktop session, outside Surefire.
 * It selects a difficulty on the menu, checks that the window stays responsive while the computer
 * thinks off the JavaFX thread, leaves and restarts matches while a decision is pending (the stale
 * answer must never be applied), and plays a full match against Hard to victory and rematch.
 */
public final class Smoke {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private static Stage stage;
    private static File output;
    private static GameController controller;

    private static void fx(Runnable action) throws Exception {
        FutureTask<Void> task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    private static boolean fxTest(BooleanSupplier test) throws Exception {
        FutureTask<Boolean> task = new FutureTask<>(test::getAsBoolean);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private static void await(BooleanSupplier test, String message) throws Exception {
        for (int i = 0; i < 200; i++) {
            if (fxTest(test)) return;
            Thread.sleep(25);
        }
        fx(() -> {
            capture("timeout");
            stage.getScene().getRoot().lookupAll(".label").forEach(n -> System.err.println("label: " + ((Label) n).getText()));
            stage.getScene().getRoot().lookupAll(".button").forEach(n -> System.err.println("button: " + ((Button) n).getText() + " disabled=" + n.isDisabled()));
        });
        throw new AssertionError("Timed out: " + message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Button button(String text) {
        return stage.getScene().getRoot().lookupAll(".button").stream()
                .filter(n -> n instanceof Button b && b.getText() != null && b.getText().contains(text))
                .map(Button.class::cast).findFirst().orElseThrow(() -> new AssertionError(text));
    }

    private static boolean label(String value) {
        return stage.getScene().getRoot().lookupAll(".label").stream()
                .anyMatch(n -> n instanceof Label l && value.equals(l.getText()));
    }

    private static void key(KeyCode key) {
        stage.getScene().getAccelerators().get(new KeyCodeCombination(key)).run();
    }

    /** Every action button lies fully inside the window. */
    private static void buttonsFit() {
        double width = stage.getScene().getWidth();
        for (String text : new String[]{"Powerup", "[R]", "[M]", "[B]"}) {
            Bounds b = button(text).localToScene(button(text).getBoundsInLocal());
            check(b.getMinX() >= 0 && b.getMaxX() <= width, text + " button clipped: " + b + " in " + width);
        }
    }

    private static void capture(String name) {
        var image = stage.getScene().snapshot(null);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        BufferedImage png = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) png.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        try {
            ImageIO.write(png, "png", new File(output, name + ".png"));
        } catch (Exception ex) { throw new AssertionError(ex); }
        System.err.println(name + " " + w + "x" + h);
    }

    @SuppressWarnings("unchecked")
    private static ChoiceBox<Difficulty> difficultyBox() {
        return (ChoiceBox<Difficulty>) stage.getScene().getRoot().lookupAll(".choice-box").iterator().next();
    }

    private static RadioButton radio(String prefix) {
        return stage.getScene().getRoot().lookupAll(".radio-button").stream()
                .filter(n -> n instanceof RadioButton r && r.getText().startsWith(prefix))
                .map(RadioButton.class::cast).findFirst().orElseThrow();
    }

    /** The human's legal step, chosen by a Medium player, entered with the keyboard accelerators. */
    private static void humanStep(Game game, ComputerPlayer helper) {
        Game.Action a = helper.choose(game);
        key(switch (a) { case POWER -> KeyCode.P; case ROLL -> KeyCode.R; case MOVE -> KeyCode.M; case BRAKE -> KeyCode.B; });
    }

    private static void run() throws Exception {
        for (int i = 0; i < 200 && stage == null; i++) {
            Thread.sleep(25);
            try {
                fx(() -> {
                    for (Window w : Window.getWindows())
                        if (w instanceof Stage s && s.isShowing()) stage = s;
                });
            } catch (IllegalStateException pending) {
                if (i == 199) throw pending;
            }
        }
        // 1. Menu: three levels, Medium by default, disabled for local play.
        fx(() -> {
            ChoiceBox<Difficulty> box = difficultyBox();
            check(box.getItems().equals(java.util.List.of(Difficulty.values())), "three difficulties");
            check(box.getValue() == Difficulty.MEDIUM && !box.isDisabled(), "Medium by default");
            radio("Local").fire();
            check(box.isDisabled(), "difficulty disabled for local play");
            radio("Against").fire();
            box.setValue(Difficulty.HARD);
            capture("menu");
            button("START").fire();
            key(KeyCode.R);
            if (!button("[M]").isDisabled()) key(KeyCode.M);
            check(label("Computer (Hard) is thinking…") || label("Computer (Hard) is frozen and will skip its turn…"),
                    "thinking label");
            check(button("[R]").isDisabled() && button("[M]").isDisabled() && button("Powerup").isDisabled(),
                    "input locked during the computer turn");
            capture("thinking");
        });
        // The JavaFX thread stays free while the computer thinks: it answers this probe at once.
        long probe = System.nanoTime();
        fx(() -> {});
        long probeMs = (System.nanoTime() - probe) / 1_000_000;
        check(probeMs < 250, "JavaFX thread blocked for " + probeMs + " ms");
        await(() -> !button("[R]").isDisabled() || !button("[M]").isDisabled(), "computer reply");
        System.err.println("FX probe during computer turn " + probeMs + " ms");

        // 2. Leaving or restarting while the computer is deciding: its answer is discarded.
        for (String exit : new String[]{"menu", "restart"}) {
            Game[] old = new Game[1];
            int[] turn = new int[1];
            fx(() -> {
                try {
                    old[0] = new Game(Role.SCARER, 41);
                } catch (Exception ex) { throw new AssertionError(ex); }
                controller = new GameController(stage, old[0], Difficulty.HARD, 7);
                key(KeyCode.R);
                if (!button("[M]").isDisabled()) key(KeyCode.M);
                check(controller.isComputerTurn(), "computer to move");
                turn[0] = old[0].getTurnNumber();
                if (exit.equals("menu")) controller.returnToMenu();
                else controller.restartGame();
            });
            Thread.sleep(2500);   // longer than the thinking limit plus the step delay
            fx(() -> {
                check(old[0].getTurnNumber() == turn[0] && old[0].getChoice() == null && !old[0].isPowerUsed(),
                        "stale computer answer reached the abandoned match");
                if (exit.equals("menu")) check(button("START") != null, "menu shown");
                else check(label("Turn: 1") || label("Turn: 2"), "fresh match shown");
            });
            System.err.println("abandoned by " + exit + ": old match stayed on turn " + turn[0]);
        }

        // 3. A full match against Hard, the human seat played by a Medium helper through the keyboard.
        Game game = new Game(Role.LAUGHER, 2024);
        ComputerPlayer helper = ComputerPlayer.create(Difficulty.MEDIUM, 5);
        fx(() -> controller = new GameController(stage, game, Difficulty.HARD, 11));
        int humanSteps = 0;
        while (true) {
            await(() -> game.getWinner() != null || !controller.isComputerTurn(), "computer step");
            if (game.getWinner() != null) break;
            fx(() -> humanStep(game, helper));
            humanSteps++;
            if (humanSteps == 6) fx(() -> capture("match"));
            check(humanSteps < 2000, "match too long");
        }
        Thread.sleep(300);
        fx(() -> {
            check(game.getWinner() != null, "match finished");
            capture("winner");
            System.err.println("winner " + game.getWinner().getName() + " (" + game.getWinner().getMonster().type()
                    + (game.getWinner() == game.getOpponent() ? ", Hard computer" : ", human seat") + ") on turn "
                    + game.getTurnNumber());
            button("Play Again").fire();
            check(label("Turn: 1"), "rematch");
            capture("rematch");
            controller.returnToMenu();
            System.err.println("PASS");
        });
    }
    public static void main(String[] args) {
        output = new File(args[0]);
        Thread worker = new Thread(() -> {
            try {
                run();
                Platform.exit();
            } catch (Throwable ex) {
                ex.printStackTrace();
                System.exit(1);
            }
        });
        worker.setDaemon(true);
        worker.start();
        Application.launch(Main.class);
    }
}
