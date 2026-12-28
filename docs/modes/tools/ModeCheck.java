package game.gui.controller;

import game.ai.Difficulty;
import game.ai.ComputerPlayer;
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

public final class ModeCheck extends Application {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private Stage stage;
    private File output;
    private Game game;
    private GameController controller;

    private void fx(Runnable action) throws Exception {
        var task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }

    private void await(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 700; i++) {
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


    private void setup() {
        click("Play");
        click("Strategy");
        click("Local two-player");
        var fields = root().lookupAll(".text-field").stream().map(TextField.class::cast).toList();
        fields.get(0).setText("Nour");
        fields.get(1).setText("Nour");
        check(((Button) root().lookup(".primary")).isDisabled(), "duplicate names");
        fields.get(1).setText("Omar");
        ((RadioButton) root().lookup("#SCARER-DASHER")).fire();
        ((RadioButton) root().lookup("#LAUGHER-SCHEMER")).fire();
        click("Player 2");
        capture("setup", 1280, 720, 1);
        capture("compact", 1080, 612, 1);
        click("Start match");
        key(KeyCode.ESCAPE);
        click("How to play");
        capture("rules", 1280, 720, 1);
        click("Back");
        click("Restart match");
        key(KeyCode.ESCAPE);
        click("Change setup");
        check(((RadioButton) control("Strategy")).isSelected() && ((RadioButton) control("Player 2")).isSelected(), "setup retention");
        click("Quick Match");
        click("Against computer");
        capture("quick", 1366, 768, 1);
        click("Home");
    }

    private void match(Content data, Rules rules, int seed, int pause, Difficulty difficulty) throws Exception {
        var opts = new MatchOptions(Role.SCARER, MonsterClass.DYNAMO, MonsterClass.SCHEMER,
                difficulty, false, rules, "Nour", "Omar");
        fx(() -> {
            Settings.CURRENT.reduced = pause < 0;
            game = new Game(data, opts.setup(seed));
            controller = new GameController(stage, game, opts, 8);
        });
        var policy = ComputerPlayer.create(Difficulty.MEDIUM, 19);
        long start = System.nanoTime();
        int commands = 0;
        boolean captured = false;
        while (commands < 600) {
            await(() -> !controller.resolving() && !controller.isComputerTurn());
            if (game.getWinner() != null) break;
            if (pause > 0) Thread.sleep(pause);
            var action = policy.choose(game);
            boolean card = action == Game.Action.PLAY_CARD || action == Game.Action.TRADE_CARD;
            boolean snapshot = !captured && card && difficulty == null;
            fx(() -> {
                if (card) {
                    Settings.CURRENT.reduced = false;
                    if (snapshot) capture("hand", 1280, 720, 1);
                    key(KeyCode.T);
                    if (snapshot) capture("decision", 1440, 900, 1);
                    click(action == Game.Action.PLAY_CARD ? "Play card" : "Trade +" + rules.cardTrade());
                    check(!game.can(Game.Action.PLAY_CARD) && controller.resolving(), "card reuse or missing playback");
                    if (pause < 0) Settings.CURRENT.reduced = true;
                } else key(switch (action) {
                    case POWER -> KeyCode.P;
                    case ROLL -> KeyCode.R;
                    case MOVE -> KeyCode.M;
                    case BRAKE -> KeyCode.B;
                    default -> throw new AssertionError(action);
                });
            });
            captured |= snapshot;
            commands++;
        }
        check(game.getWinner() != null, "match timed out");
        System.out.printf("%s seed=%d delay=%d cpu=%s turns=%d humanCommands=%d seconds=%.2f%n",
                rules.name(), seed, pause, difficulty, game.getTurnNumber(), commands, (System.nanoTime() - start)/1e9);
        fx(() -> {
            if (rules.holdsCards() && difficulty == null) capture("result", 1280, 720, 1);
            click("Play again");
            check(root().lookupAll(".tile").size() == 100, "rematch");
            key(KeyCode.ESCAPE);
            click("Change setup");
            check(((RadioButton) control(rules.title())).isSelected(), "mode lost");
            click("Home");
        });
    }

    private void run() throws Exception {
        Content data = Content.load();
        if (getParameters().getRaw().contains("time")) {
            match(data, Rules.QUICK, 1, 0, null);
            match(data, Rules.QUICK, 2, 2000, null);
        } else {
            fx(this::setup);
            if (getParameters().getRaw().contains("screens")) {
                match(data, Rules.STRATEGY, 0, -1, null);
                return;
            }
            for (var rules : new Rules[]{Rules.STRATEGY, Rules.QUICK, Rules.CLASSIC}) {
                match(data, rules, 0, -1, null);
                for (var difficulty : Difficulty.values()) match(data, rules, 3, -1, difficulty);
            }
        }
        System.out.println("PASS");
    }

    @Override public void start(Stage stage) {
        this.stage = stage;
        output = new File(getParameters().getRaw().get(0));
        output.mkdirs();
        Settings.CURRENT.reduced = true;
        Settings.CURRENT.muted = true;
        Settings.CURRENT.pace = getParameters().getRaw().contains("time") ? Settings.Pace.NORMAL : Settings.Pace.EXPRESS;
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
