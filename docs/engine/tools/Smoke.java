package game.gui.controller;

import game.engine.*;
import game.gui.Main;
import game.gui.view.StartView;
import javafx.application.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.stage.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.concurrent.*;

/** Standalone native smoke test. Run in a desktop session, outside Surefire. */
public final class Smoke {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private static Stage stage;
    private static File output;
    private static int purchases;

    private static void fx(Runnable action) throws Exception {
        FutureTask<Void> task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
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
        fx(() -> {
            capture("menu");
            button("START").fire();
            key(KeyCode.R);
            key(KeyCode.R);
            check(button("Roll dice").isDisabled() && label("Turn: 2"), "input during computer turn");
        });
        Thread.sleep(1300);
        fx(() -> {
            check(label("Turn: 3") && !button("Roll dice").isDisabled(), "delayed reply");
            capture("computer");
            new StartView(stage);
            stage.getScene().getRoot().lookupAll(".radio-button").stream()
                    .filter(n -> n instanceof RadioButton r && r.getText().startsWith("Local"))
                    .map(RadioButton.class::cast).findFirst().orElseThrow().fire();
            button("START").fire();
            button("Roll dice").fire();
            check(label("Turn: 2") && !button("Roll dice").isDisabled(), "local handoff");
        });

        Game game = new Game(Role.SCARER, 28);
        fx(() -> new GameController(stage, game, false));
        for (int i = 0; i < 120 && game.getWinner() == null; i++) {
            fx(() -> {
                if (ComputerPolicy.choose(game) == Game.Action.POWER) {
                    int before = game.getCurrent().getEnergy();
                    key(KeyCode.P);
                    int after = game.getCurrent().getEnergy();
                    key(KeyCode.P);
                    check(game.getCurrent().getEnergy() == after && after == before - Constants.POWERUP_COST,
                            "one exact payment");
                    purchases++;
                    System.err.println("P twice: " + before + " -> " + after);
                    check(game.isPowerUsed() && button("Powerup").isDisabled(), "power once");
                    capture("power");
                } else {
                    key(KeyCode.R);
                    if (game.getTurnNumber() == 20) capture("local");
                }
            });
            Thread.sleep(20);
        }
        fx(() -> {
            check(game.getWinner() != null && game.getTurnNumber() == 86, "seed 28 outcome");
            check(purchases == 1, "expected a power purchase");
            capture("winner");
            button("Play Again").fire();
            check(label("Turn: 1") && label("Deck: 24 cards"), "rematch");
            capture("rematch");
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
