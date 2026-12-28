package game.gui.controller;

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
 * Goal 03 native smoke test for the Classic rules. Run in a desktop session, outside Surefire.
 * It drives the real window through buttons and accelerators: the computer's two-step turn, a
 * brake choice, a power purchase, a finish recharge, victory and rematch.
 */
public final class Smoke {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private static Stage stage;
    private static File output;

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

    /** A seed whose computer-played game shows a brake, a purchase and a recharge, and its length. */
    private static long[] pickSeed() throws Exception {
        for (long seed = 1; seed < 500; seed++) {
            Game g = new Game(Role.SCARER, seed);
            boolean braked = false, bought = false, recharged = false;
            while (g.getWinner() == null && g.getTurnNumber() <= 300) {
                Game.Action a = ComputerPolicy.choose(g);
                braked |= a == Game.Action.BRAKE;
                bought |= a == Game.Action.POWER;
                recharged |= a == Game.Action.ROLL && g.recharging(g.getCurrent());
                g.submit(g.command(a));
            }
            if (g.getWinner() != null && braked && bought && recharged) return new long[]{seed, g.getTurnNumber()};
        }
        throw new AssertionError("no seed");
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
            buttonsFit();
            check(button("[M]").isDisabled() && button("[B]").isDisabled(), "no choice before a roll");
            key(KeyCode.R);
            // The opening game is unseeded: a roll may offer a choice, which the human must settle.
            if (!button("[M]").isDisabled()) {
                check(button("[R]").isDisabled() && button("Powerup").isDisabled(), "only M or B while choosing");
                key(KeyCode.M);
            }
            key(KeyCode.R);
            check(button("[R]").isDisabled() && button("[M]").isDisabled(), "input locked during the computer turn");
        });
        // The computer may need two steps (roll, then move or brake), each after the delay.
        await(() -> label("Turn: 3") && !button("[R]").isDisabled() || label("Turn: 2") && button("[M]").isDisabled()
                && !button("[R]").isDisabled(), "computer reply");
        fx(() -> {
            capture("computer");
            new StartView(stage);
            stage.getScene().getRoot().lookupAll(".radio-button").stream()
                    .filter(n -> n instanceof RadioButton r && r.getText().startsWith("Local"))
                    .map(RadioButton.class::cast).findFirst().orElseThrow().fire();
            button("START").fire();
        });

        long[] picked = pickSeed();
        Game game = new Game(Role.SCARER, picked[0]);
        System.err.println("seed " + picked[0] + " expected turns " + picked[1]);
        fx(() -> new GameController(stage, game, false));
        int[] seen = new int[3];
        for (int i = 0; i < 1000 && game.getWinner() == null; i++) {
            fx(() -> {
                Game.Action a = ComputerPolicy.choose(game);
                Player p = game.getCurrent();
                switch (a) {
                    case POWER -> {
                        int before = p.getEnergy();
                        key(KeyCode.P);
                        key(KeyCode.P);
                        check(p.getEnergy() >= before - game.getRules().powerupCost() && game.isPowerUsed()
                                && button("Powerup").isDisabled(), "one purchase per turn");
                        if (seen[1]++ == 0) capture("power");
                    }
                    case MOVE, BRAKE -> {
                        Game.Choice c = game.getChoice();
                        check(button("Move to " + c.moveDestination()) != null
                                && button("Brake at " + c.brakeDestination()) != null
                                && button("[R]").isDisabled() && button("Powerup").isDisabled(), "choice buttons");
                        buttonsFit();
                        if (seen[0]++ == 0) capture("choice");
                        key(a == Game.Action.MOVE ? KeyCode.M : KeyCode.B);
                        check(game.getChoice() == null, "choice resolved");
                    }
                    case ROLL -> {
                        if (game.recharging(p)) {
                            check(button("[R]").getText().startsWith("Recharge +150"), "recharge label");
                            if (seen[2]++ == 0) capture("recharge");
                        } else check(button("[R]").getText().startsWith("Roll dice"), "roll label");
                        key(KeyCode.R);
                    }
                }
            });
        }
        fx(() -> {
            check(game.getWinner() != null && game.getTurnNumber() == picked[1], "seeded outcome reproduced");
            check(seen[0] > 0 && seen[1] > 0 && seen[2] > 0, "brake, power and recharge all exercised");
            capture("winner");
            button("Play Again").fire();
            check(label("Turn: 1") && label("Deck: 24 cards"), "rematch");
            capture("rematch");
            System.err.println("choices " + seen[0] + ", powers " + seen[1] + ", recharges " + seen[2]
                    + ", winner " + game.getWinner().getName() + " on turn " + game.getTurnNumber());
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
