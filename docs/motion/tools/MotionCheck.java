package game.gui.controller;

import game.ai.Difficulty;
import game.engine.*;
import game.engine.monsters.MonsterClass;
import game.gui.Main;
import game.gui.Settings;
import game.gui.sound.Sound;
import javafx.animation.AnimationTimer;
import java.util.*;
import static game.gui.Settings.CURRENT;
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

public final class MotionCheck extends Application {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private Stage stage;
    private File output;
    private Game game;
    private GameController controller;
    private final Main app = new Main();
    private final List<Long> pulses = new ArrayList<>();
    private boolean timing;
    private long last;
    private final MatchOptions options = new MatchOptions(Role.SCARER, MonsterClass.DASHER,
            MonsterClass.MULTITASKER, null, false);

    private void fx(Runnable action) throws Exception {
        var task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }

    private void await(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 900; i++) {
            FutureTask<Boolean> test = new FutureTask<>(condition::getAsBoolean);
            Platform.runLater(test);
            if (test.get(10, TimeUnit.SECONDS)) return;
            Thread.sleep(12);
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


    private void startMatch(Content content) {
        game = new Game(content, options.setup(64));
        controller = new GameController(stage, game, options, 7);
    }

    private static String state(Game g) {
        return g.getTurnNumber() + "/" + g.getCurrent().getName() + "/" + g.getLastDiceRoll()
                + "/" + g.getChoice() + "/" + g.isPowerUsed() + "/" + g.getBoard().cardsRemaining()
                + "/" + racer(g.getPlayer()) + "/" + racer(g.getOpponent());
    }

    private static String racer(Player p) {
        return List.of(p.getPosition(), p.getEnergy(), p.getSpeedTurns(), p.getConfusionTurns(),
                p.isShielded(), p.isFrozen(), p.hasWon()).toString();
    }

    private void press(Game.Action action) {
        key(switch (action) {
            case POWER -> KeyCode.P;
            case PLAY_CARD, TRADE_CARD -> throw new AssertionError("Classic has no held cards");
            case ROLL -> KeyCode.R;
            case MOVE -> KeyCode.M;
            case BRAKE -> KeyCode.B;
        });
    }

    private String visible() {
        var texts = new ArrayList<String>();
        for (Node n : root().lookupAll(".label")) {
            if (n instanceof Label l && l.isVisible() && !l.getText().isEmpty()
                    && !l.getText().endsWith(" played") && !l.getText().equals("Rolling…")
                    && !l.getStyleClass().contains("number") && !l.getStyleClass().contains("value")) {
                boolean shown = true;
                // Goal 09: the results rewards depend on the saved profile, not on the motion mode.
                for (Node parent = n; parent != null; parent = parent.getParent())
                    shown &= parent.isVisible() && !"rewards".equals(parent.getId());
                if (shown) texts.add(l.getText());
            }
        }
        for (int i = 0; i < 100; i++) {
            var tile = root().lookup("#cell-" + i);
            if (tile != null && (tile.lookup(".chip") != null || tile.getStyleClass().contains("spent")))
                texts.add(i + "/" + tile.lookupAll(".chip").size() + "/" + tile.getStyleClass());
        }
        Collections.sort(texts);
        return texts.toString();
    }

    private final List<String> reference = new ArrayList<>();

    private void trace(Content content, String mode) throws Exception {
        var oracle = new Game(content, options.setup(64));
        var history = new MatchRecord();
        fx(() -> {
            CURRENT.reduced = mode.equals("reduced");
            CURRENT.pace = mode.equals("fast") ? Settings.Pace.EXPRESS : Settings.Pace.NORMAL;
            startMatch(content);
            pulses.clear();
        });
        Thread.sleep(240);
        long elapsed = 0;
        int count = 0;
        var kinds = EnumSet.noneOf(GameEvent.Kind.class);
        while (oracle.getWinner() == null && count < 400) {
            var action = ComputerPolicy.choose(oracle);
            var result = oracle.submit(oracle.command(action));
            history.record(result.events());
            result.events().forEach(e -> kinds.add(e.kind()));
            int index = count++;
            long start = System.nanoTime();
            fx(() -> {
                last = 0;
                timing = true;
                press(action);
                if (controller.resolving()) {
                    press(action);
                    controller.handleRollDice();
                    controller.handleMove();
                    if (mode.equals("skip")) key(KeyCode.F);
                }
                check(state(game).equals(state(oracle)), "rapid input " + index + " " + action + " " + state(game) + " vs " + state(oracle));
            });
            await(() -> !controller.resolving());
            elapsed += System.nanoTime() - start;
            fx(() -> {
                timing = false;
                check(state(game).equals(state(oracle)), "diverged at " + index);
                if (game.getWinner() == null && index % 12 == 0) {
                    key(KeyCode.H);
                    check(((TextArea) root().lookup(".text-area")).getText().equals(history.history()), "history " + index);
                    key(KeyCode.ESCAPE);
                }
                var ui = visible();
                if (mode.equals("normal")) reference.add(ui);
                else check(reference.get(index).equals(ui), "UI " + index + " " + reference.get(index) + " vs " + ui);
            });
        }
        int steps = count;
        long ms = elapsed / 1000000;
        fx(() -> {
            check(game.getWinner() != null, "winner");
            Collections.sort(pulses);
            System.out.printf("%s %d commands, %d turns, %d ms total, %.1f ms/command, %d pulses", mode,
                    steps, game.getTurnNumber(), ms, ms / (double) steps, pulses.size());
            if (!pulses.isEmpty()) System.out.printf(", median %.1f ms p95 %.1f ms",
                    pulses.get(pulses.size()/2)/1e6, pulses.get(pulses.size()*95/100)/1e6);
            System.out.println(" " + kinds);
            if (mode.equals("normal")) capture("victory", 1280, 720, 1);
            click("Play again");
            check(root().lookup("#race-board") != null, "rematch");
            key(KeyCode.ESCAPE);
            click("Home");
        });
    }

    private record Fixture(Game.Snapshot before, Game.Action action, String after, GameEvent event) {}

    /** Find difficult effects by playing legal games, never by changing a live player's fields. */
    private void fixtures(Content content) throws Exception {
        var wanted = EnumSet.of(GameEvent.Kind.DRAW, GameEvent.Kind.SWAP, GameEvent.Kind.TRANSPORT,
                GameEvent.Kind.FREEZE, GameEvent.Kind.SKIP, GameEvent.Kind.ENCOUNTER, GameEvent.Kind.POWER,
                GameEvent.Kind.RESET, GameEvent.Kind.DOOR, GameEvent.Kind.BLOCK, GameEvent.Kind.SHIELD);
        Map<GameEvent.Kind,Fixture> cases = new EnumMap<>(GameEvent.Kind.class);
        Fixture spill = null;
        for (int seed = 0; (!wanted.isEmpty() || spill == null) && seed < 180; seed++) {
            var g = new Game(content, new Game.Setup(Role.SCARER, seed, Rules.CLASSIC,
                    MonsterClass.DYNAMO, MonsterClass.SCHEMER));
            while (g.getWinner() == null && g.getTurnNumber() < 160) {
                var action = g.can(Game.Action.POWER) ? Game.Action.POWER
                        : g.getChoice() == null ? Game.Action.ROLL : Game.Action.MOVE;
                var before = g.snapshot();
                var result = g.submit(g.command(action));
                for (var e : result.events()) {
                    if (spill == null && e.kind() == GameEvent.Kind.TRANSPORT && e.before() > e.after())
                        spill = new Fixture(before, action, state(g), e);
                    if (wanted.remove(e.kind())) cases.put(e.kind(), new Fixture(before, action, state(g), e));
                }
            }
        }
        check(wanted.isEmpty(), "missing cases " + wanted);
        check(spill != null, "contamination");
        var samples = new ArrayList<>(cases.values());
        samples.add(spill);
        for (var step : samples) {
            String id = step == spill ? "spill" : step.event.kind().name().toLowerCase(Locale.ROOT);
            fx(() -> {
                CURRENT.reduced = false;
                CURRENT.pace = Settings.Pace.NORMAL;
                game = step.before.restore();
                controller = new GameController(stage, game, (Difficulty) null, 7);
                press(step.action());
            });
            await(() -> {
                var prompt = (Label) root().lookup(".reason");
                return prompt != null && MatchRecord.describe(step.event).equals(prompt.getText());
            });
            Thread.sleep(id.equals("draw") ? 250 : 156);
            fx(() -> {
                if (id.equals("draw")) capture(id, 1366, 768, 1);
                else if (id.equals("power")) capture(id, 1440, 900, 1);
                else if (id.equals("swap")) capture(id, 1920, 1080, 1);
                else capture(id, 1280, 720, 1);
                System.out.println(step.event + " seed " + game.getSeed());
            });
            await(() -> !controller.resolving());
            fx(() -> {
                check(step.after.equals(state(game)), "fixture " + id);
                key(KeyCode.ESCAPE);
                click("Home");
            });
        }
        fx(() -> {
            var cpu = new MatchOptions(Role.SCARER, MonsterClass.DASHER, MonsterClass.DYNAMO,
                    Difficulty.HARD, true);
            game = new Game(content, cpu.setup(64));
            controller = new GameController(stage, game, cpu, 7);
        });
        await(controller::resolving);
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("How to play");
        });
        Thread.sleep(850);
        fx(() -> {
            check(controller.resolving(), "CPU pause");
            click("Back");
            click("Resume");
            key(KeyCode.F);
        });
        await(() -> controller.resolving() || !controller.isComputerTurn());
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("Home");
        });
        String abandoned = state(game);
        Thread.sleep(1000);
        fx(() -> {
            control("Play");
            check(!controller.resolving() && abandoned.equals(state(game)), "stale CPU");
            System.out.println("PASS fixtures, CPU pause and cancellation");
        });
    }

    private void run() throws Exception {
        Content content = Content.load();
        // Goal 09: first-match tips come and go with the profile; keep them out of the trace comparisons.
        CURRENT.tips = false;
        Thread.sleep(560);
        fx(() -> {
            System.out.println("Audio running " + Sound.PLAYER.running() + " unavailable " + Sound.PLAYER.unavailable());
            System.out.println("Loaded " + CURRENT.master + "/" + CURRENT.music + "/" + CURRENT.effects
                    + "/" + CURRENT.muted + "/" + CURRENT.reduced + "/" + CURRENT.pace);
            capture("home", 1280, 720, 1);
            click("Settings");
        });
        Thread.sleep(200);
        fx(() -> {
            capture("settings", 1280, 720, 1);
            for (Node n : root().lookupAll(".slider")) {
                var slider = (Slider) n;
                slider.setValue(switch (slider.getAccessibleText()) {
                    case "Master" -> 51;
                    case "Music" -> 27;
                    default -> 63;
                });
            }
            if (CURRENT.muted) click("Unmute sound");
            click("Mute sound");
            check(CURRENT.muted, "mute");
            click("Unmute sound");
            click("Back");
            CURRENT.reduced = false;
            CURRENT.pace = Settings.Pace.NORMAL;
            startMatch(content);
        });
        Thread.sleep(280);
        fx(() -> {
            click("Roll  R");
            for (int i = 0; i < 12; i++) key(KeyCode.M);
            check(controller.resolving() && game.getChoice() != null, "double roll");
        });
        Thread.sleep(145);
        fx(() -> {
            capture("rolling", 1366, 768, 1);
            key(KeyCode.ESCAPE);
            capture("paused", 1280, 720, 1);
            click("Settings");
        });
        Thread.sleep(650);
        fx(() -> {
            check(controller.resolving(), "pause");
            click("Back");
            click("Resume");
            key(KeyCode.F);
            check(!controller.resolving(), "skip");
            key(KeyCode.M);
            check(controller.resolving(), "movement");
            key(KeyCode.ESCAPE);
            click("Restart match");
            click("Restart");
            check(!controller.resolving(), "restart");
            key(KeyCode.R);
            key(KeyCode.ESCAPE);
            click("Home");
        });
        Thread.sleep(780);
        fx(() -> {
            control("Play");
            System.out.println("PASS rapid input, pause, resume, skip, restart, Home");
        });
        if (getParameters().getRaw().contains("frames")) fixtures(content);
        if (!getParameters().getRaw().contains("quick"))
            for (var mode : List.of("normal", "fast", "reduced", "skip")) trace(content, mode);
        fx(() -> {
            CURRENT.pace = Settings.Pace.SLOW;
            CURRENT.reduced = false;
            startMatch(content);
            key(KeyCode.R);
            key(KeyCode.ESCAPE);
            click("Settings");
            ((ChoiceBox<?>) root().lookup(".choice-box")).getSelectionModel().select(Settings.Pace.FAST.ordinal());
            ((CheckBox) root().lookup(".check-box")).fire();
            click("Mute sound");
            click("Back");
            click("Resume");
            check(CURRENT.pace == Settings.Pace.FAST && CURRENT.reduced && CURRENT.muted, "setting controls");
            check(!controller.resolving() && game.getChoice() != null, "reduced while paused");
            stage.close();
            app.stop();
        });
        for (int i = 0; i < 60 && Sound.PLAYER.running(); i++) Thread.sleep(20);
        check(!Sound.PLAYER.running(), "mixer stayed open");
        System.out.println("PASS shutdown");
    }

    @Override public void start(Stage stage) {
        this.stage = stage;
        output = new File(getParameters().getRaw().get(0));
        output.mkdirs();
        Platform.setImplicitExit(false);
        app.start(stage);
        new AnimationTimer() {
            public void handle(long now) {
                if (!timing) return;
                if (last != 0) pulses.add(now - last);
                last = now;
            }
        }.start();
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
