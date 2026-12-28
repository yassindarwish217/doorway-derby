package game.gui.controller;

import game.ai.Difficulty;
import game.engine.*;
import game.engine.monsters.MonsterClass;
import game.gui.Main;
import game.gui.Settings;
import game.gui.factory.RaceBoard;
import javafx.application.*;
import javafx.geometry.Bounds;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public final class BoardCheck extends Application {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private Stage stage;
    private File output;
    private Game game;
    private boolean power, card, choice;

    private void fx(Runnable action) throws Exception {
        var task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }

    private void await(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 250; i++) {
            FutureTask<Boolean> test = new FutureTask<>(condition::getAsBoolean);
            Platform.runLater(test);
            if (test.get(10, TimeUnit.SECONDS)) return;
            Thread.sleep(30);
        }
        throw new AssertionError("Timeout");
    }

    private Parent root() { return stage.getScene().getRoot(); }

    private void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private ButtonBase control(String name) {
        return root().lookupAll("*").stream().filter(n -> n instanceof ButtonBase b && name.equals(b.getText()))
                .map(ButtonBase.class::cast).filter(n -> !n.isDisabled()).findFirst()
                .orElseThrow(() -> new AssertionError(name));
    }

    private void click(String name) { control(name).fire(); }

    private void key(KeyCode code) {
        Node target = stage.getScene().getFocusOwner();
        if (target == null || target.getScene() == null) target = root();
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
        root().fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false));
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
        System.out.println(name + " " + w + "x" + h + " @" + scale);
        for (Node n : root.lookupAll("*")) {
            if (!(n instanceof ButtonBase || n.getStyleClass().contains("tile"))) continue;
            Bounds b = n.localToScene(n.getLayoutBounds());
            if (b.getMinX() < -1 || b.getMinY() < -1 || b.getMaxY() > h + 1 || b.getMaxX() > w + 1)
                throw new AssertionError("Outside window " + n + " " + b);
        }
        root.resize(stage.getScene().getWidth(), stage.getScene().getHeight());
        root.layout();
    }

    private void menu() {
        capture("home", 1280, 720, 1);
        click("Credits");
        click("Home");
        click("How to play");
        capture("guide", 1280, 720, 1);
        click("Back");
        click("Play");
        capture("default-setup", 1080, 612, 1);
        click("Local two-player");
        check(root().lookup(".choice-box").isDisabled(), "local difficulty");
        click("Swap teams");
        ((RadioButton) root().lookup("#LAUGHER-SCHEMER")).fire();
        ((RadioButton) root().lookup("#SCARER-MULTITASKER")).fire();
        click("Player 2");
        capture("setup", 1280, 720, 1);
        capture("small-setup", 1080, 612, 1);
        click("Start match");
        check(root().lookupAll(".tile").size() == 100, "100 cells");
        check(root().lookupAll(".heading").stream().anyMatch(n -> ((Label)n).getText().contains("Mothimble")), "opening");
        capture("crowded", 1366, 768, 1);
        key(KeyCode.ESCAPE);
        capture("pause", 1280, 720, 1);
        click("How to play");
        click("Back");
        click("Resume");
        RaceBoard board = (RaceBoard) root().lookup("#race-board");
        board.requestFocus();
        key(KeyCode.RIGHT);
        key(KeyCode.ENTER);
        capture("inspect", 1280, 720, 1);
        click("Back to match");
        key(KeyCode.C);
        capture("cards", 1280, 720, 1);
        click("Back to match");
        key(KeyCode.ESCAPE);
        click("Restart match");
        key(KeyCode.ESCAPE);
        click("Change setup");
        check(((RadioButton) root().lookup("#LAUGHER-SCHEMER")).isSelected(), "retained selection");
        click("Home");
    }

    private void start(Content content, Difficulty difficulty) {
        var options = new MatchOptions(Role.SCARER, MonsterClass.DASHER, MonsterClass.MULTITASKER,
                difficulty, difficulty != null);
        game = new Game(content, options.setup(64));
        new GameController(stage, game, options, 7);
    }

    private void step(boolean captures) {
        int turn = game.getTurnNumber();
        var action = ComputerPolicy.choose(game);
        key(switch (action) {
            case PLAY_CARD, TRADE_CARD -> throw new AssertionError("Classic has no held cards");
            case ROLL -> KeyCode.R;
            case POWER -> KeyCode.P;
            case MOVE -> KeyCode.M;
            case BRAKE -> KeyCode.B;
        });
        if (game.getWinner() != null) return;
        check(game.getTurnNumber() > turn || game.isPowerUsed() || game.getChoice() != null, "no progress");
        if (!captures) return;
        if (action == Game.Action.POWER && !power) {
            capture("power", 1440, 900, 1);
            power = true;
        }
        if (game.getTurnNumber() > 10 && game.getChoice() != null && !choice) {
            capture("choice", 1280, 720, 1);
            var pending = game.getChoice();
            key(KeyCode.R);
            key(KeyCode.R);
            key(KeyCode.P);
            check(game.getChoice() == pending, "pending choice overwritten");
            key(KeyCode.H);
            capture("history", 1280, 720, 1);
            key(KeyCode.ESCAPE);
            choice = true;
        }
        if (!card && game.getBoard().cardsRemaining() < 24) {
            capture("card", 1366, 768, 1);
            card = true;
        }
    }

    /** Find a legal crowded state without directly changing engine fields. */
    private static Game stacked(Content content) {
        for (int seed = 0; seed < 1000; seed++) {
            Game sample = new Game(content, new Game.Setup(Role.SCARER, seed, Rules.CLASSIC,
                    MonsterClass.DASHER, MonsterClass.DYNAMO));
            while (sample.getWinner() == null && sample.getTurnNumber() < 160) {
                Player p = sample.getPlayer();
                int effects = (p.isConfused() ? 1 : 0) + (p.isShielded() ? 1 : 0)
                        + (p.isFrozen() ? 1 : 0) + (p.getSpeedTurns() > 0 ? 1 : 0);
                if (effects >= 3) return sample;
                sample.submit(sample.command(ComputerPolicy.choose(sample)));
            }
        }
        throw new AssertionError("Cannot find stacked state");
    }

    private void run() throws Exception {
        Content content = Content.load();
        Game stacked = stacked(content);
        fx(() -> {
            System.out.println("Display scale " + stage.getOutputScaleX());
            menu();
            new GameController(stage, stacked, null);
            System.out.println("Stacked effects seed " + stacked.getSeed() + " turn " + stacked.getTurnNumber());
            capture("stacked", 1080, 612, 1);
            key(KeyCode.ESCAPE);
            click("Home");
            start(content, null);
            key(KeyCode.M);
            key(KeyCode.B);
            key(KeyCode.P);
            check(game.getTurnNumber() == 1 && !game.isPowerUsed(), "invalid before roll");
            stage.setWidth(1130);
            stage.setHeight(680);
        });
        Thread.sleep(350);
        fx(() -> {
            System.out.println("Native resize " + stage.getScene().getWidth() + "x" + stage.getScene().getHeight());
            capture("minimum", 1080, 612, 1);
            capture("fresh", 1280, 720, 1);
            capture("large", 1920, 1080, 1);
            capture("retina", 1280, 720, 2);
            click("Fullscreen  F11");
        });
        await(stage::isFullScreen);
        Thread.sleep(700);
        fx(() -> {
            System.out.println("Fullscreen scene " + stage.getScene().getWidth() + "x" + stage.getScene().getHeight());
            click("Window  F11");
        });
        await(() -> !stage.isFullScreen());
        Thread.sleep(600);
        fx(() -> {
            for (int i = 0; i < 600 && game.getWinner() == null; i++) step(true);
            check(game.getWinner() != null && power && choice, "local match");
            System.out.println("Local winner " + game.getWinner().getName() + " turn " + game.getTurnNumber());
            capture("results", 1280, 720, 1);
            var scores = (javafx.scene.layout.GridPane) root().lookup(".scoreboard");
            String totals = scores.getChildren().stream().map(n -> ((Label) n).getText())
                    .collect(java.util.stream.Collectors.joining("|"));
            // Goal 10 retuned the Classic Dasher, so seed 64 now ends on turn 47 (it was 1|3, 1|1, 8|12 on turn 45).
            check(totals.contains("Cards drawn|1|1|Powers used|1|1|Doors opened|9|10"), totals);
            click("Play again");
            check(root().lookupAll(".tile").size() == 100, "rematch");
            key(KeyCode.ESCAPE);
            click("Home");
            start(content, Difficulty.HARD);
            key(KeyCode.ESCAPE);
            key(KeyCode.R);
            key(KeyCode.P);
            click("How to play");
        });
        Thread.sleep(1800);
        fx(() -> {
            check(game.getTurnNumber() == 1 && game.getChoice() == null && !game.isPowerUsed(), "paused CPU advanced");
            click("Back");
            click("Resume");
        });
        for (int i = 0; i < 600; i++) {
            await(() -> game.getWinner() != null || game.getCurrent() == game.getOpponent());
            if (game.getWinner() != null) break;
            fx(() -> step(false));
        }
        fx(() -> {
            check(game.getWinner() != null, "Hard match");
            System.out.println("Hard match winner " + game.getWinner().getName() + " turn " + game.getTurnNumber());
            capture("hard-results", 1280, 720, 1);
            click("Change setup");
            click("Home");
            start(content, Difficulty.HARD);
            key(KeyCode.ESCAPE);
            click("Home");
        });
        Thread.sleep(1800);
        fx(() -> {
            check(game.getTurnNumber() == 1 && game.getChoice() == null && !game.isPowerUsed(), "abandoned CPU advanced");
            System.out.println("PASS");
        });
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
}
