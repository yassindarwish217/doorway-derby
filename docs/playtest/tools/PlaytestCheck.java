package game.gui.controller;

import game.ai.Budget;
import game.ai.ComputerPlayer;
import game.ai.Difficulty;
import game.engine.Content;
import game.engine.Game;
import game.engine.GameEvent;
import game.engine.Role;
import game.engine.Rules;
import game.engine.monsters.MonsterClass;
import game.gui.Main;
import game.gui.Settings;
import game.progress.Lesson;
import game.progress.SavedMatch;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.*;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.text.Text;
import javafx.scene.transform.Scale;
import javafx.stage.Screen;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Goal 11 hands-on review of the real JavaFX application, on an isolated profile.
 * <ul>
 *   <li>{@code tour}: every required screen at 1280×720, 1366×768, 1440×900 and 1920×1080, a 2× capture,
 *       native window sizes and fullscreen. Each capture is checked for truncated text and controls
 *       outside the window; findings go to {@code findings.txt}, never silently.</li>
 *   <li>{@code lessons}: every scene of every mini lesson by keyboard with a weaker and the good answer, then a
 *       practice match with hints. Writes {@code lessons.csv}.</li>
 *   <li>{@code matches}: complete Classic, Strategy and Quick matches, two local seats and against Easy,
 *       Medium and Hard, at normal animation speed. Writes {@code matches.csv}.</li>
 *   <li>{@code stress}: illegal and repeated input, interrupted animations, settings changed mid-turn,
 *       restarts during computer thinking, rematches, menu returns and duplicate-event replay checks.</li>
 *   <li>{@code crash} then {@code recover}: the process halts during a computer turn and a new launch continues.</li>
 * </ul>
 * Usage: {@code PlaytestCheck <output dir> <phase> [pass label]}.
 */
public final class PlaytestCheck extends Application {
    private static final int[][] SIZES = {{1280, 720}, {1366, 768}, {1440, 900}, {1920, 1080}};
    private Stage stage;
    private File output;
    private String pass = "pass";
    private final List<String> findings = new ArrayList<>();
    private final List<String> matrix = new ArrayList<>();
    private int checks;

    // ------------------------------------------------------------------ plumbing

    private void fx(Runnable action) throws Exception {
        var task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(60, TimeUnit.SECONDS);
    }

    private <T> T on(Callable<T> read) throws Exception {
        var task = new FutureTask<>(read);
        Platform.runLater(task);
        return task.get(60, TimeUnit.SECONDS);
    }

    private void await(BooleanSupplier condition) throws Exception { await(condition, 90_000); }

    private void await(BooleanSupplier condition, long millis) throws Exception {
        long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            FutureTask<Boolean> test = new FutureTask<>(condition::getAsBoolean);
            Platform.runLater(test);
            if (test.get(10, TimeUnit.SECONDS)) return;
            Thread.sleep(15);
        }
        throw new AssertionError("Timeout");
    }

    private Parent root() { return stage.getScene().getRoot(); }

    private void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        checks++;
        System.out.println("  ok  " + message);
    }

    private ButtonBase control(String name) {
        return root().lookupAll("*").stream().filter(n -> n instanceof ButtonBase b && name.equals(b.getText()))
                .map(ButtonBase.class::cast).filter(n -> !n.isDisabled() && shown(n)).findFirst()
                .orElseThrow(() -> new AssertionError("No enabled control " + name));
    }

    private ButtonBase startsWith(String prefix) {
        return root().lookupAll("*").stream().filter(n -> n instanceof ButtonBase b && b.getText() != null
                        && b.getText().startsWith(prefix)).map(ButtonBase.class::cast)
                .filter(n -> !n.isDisabled() && shown(n)).findFirst()
                .orElseThrow(() -> new AssertionError("No enabled control starting " + prefix));
    }

    private boolean visibleText(String fragment) {
        return root().lookupAll("*").stream().anyMatch(n -> n instanceof Labeled l && l.getText() != null
                && l.getText().contains(fragment) && shown(n));
    }

    private static boolean shown(Node n) {
        for (Node p = n; p != null; p = p.getParent()) if (!p.isVisible()) return false;
        return n.getScene() != null;
    }

    private void click(String name) { control(name).fire(); }

    private void key(KeyCode code) {
        Node target = stage.getScene().getFocusOwner();
        if (target == null || target.getScene() == null) target = root();
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
        root().fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false));
    }

    private void press(KeyCode code) {
        Node target = stage.getScene().getFocusOwner();
        if (target == null || target.getScene() == null) target = root();
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    private void tab(boolean back) {
        Node target = stage.getScene().getFocusOwner();
        if (target == null) target = root();
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, back, false, false, false));
    }

    private GameController controller() { return GameController.shown; }

    private boolean dialogOpen() {
        return root().lookupAll(".curtain").stream().anyMatch(PlaytestCheck::shown);
    }

    private boolean ready() {
        var c = controller();
        return c != null && c.game().getWinner() == null && !c.resolving() && !c.isComputerTurn() && !dialogOpen();
    }

    private boolean over() {
        return controller() == null || controller().game().getWinner() != null;
    }

    // ------------------------------------------------------------------ capture and inspection

    private static boolean scrolled(Node node) {
        for (Node p = node.getParent(); p != null; p = p.getParent()) if (p instanceof ScrollPane) return true;
        return false;
    }

    /** Lays the window out at w×h, saves a PNG and records truncated text and controls outside the window. */
    private void capture(String state, int w, int h, int scale) {
        var root = root();
        root.resize(w, h);
        root.applyCss();
        root.layout();
        root.applyCss();
        root.layout();
        var params = new SnapshotParameters();
        params.setTransform(new Scale(scale, scale));
        params.setViewport(new Rectangle2D(0, 0, w * scale, h * scale));
        WritableImage image = root.snapshot(params, null);
        String file = state + "-" + w + "x" + h + (scale > 1 ? "@" + scale + "x" : "") + ".png";
        write(image, new File(new File(output, pass), file));
        int issues = inspect(state + " " + w + "x" + h, w, h);
        matrix.add(String.join(",", pass, state, w + "x" + h, scale + "x", "logical", Integer.toString(issues), pass + "/" + file));
        System.out.println("  capture " + pass + "/" + file + (issues == 0 ? "" : "  issues " + issues));
        root.resize(stage.getScene().getWidth(), stage.getScene().getHeight());
        root.layout();
    }

    /** The real window as the user sees it, without resizing the scene root. */
    private void nativeCapture(String state) {
        var scene = stage.getScene();
        WritableImage image = scene.snapshot(null);
        int w = (int) scene.getWidth(), h = (int) scene.getHeight();
        String file = state + "-" + w + "x" + h + "-native.png";
        write(image, new File(new File(output, pass), file));
        int issues = inspect(state + " native " + w + "x" + h, w, h);
        matrix.add(String.join(",", pass, state, w + "x" + h, "1x", stage.isFullScreen() ? "native fullscreen" : "native window",
                Integer.toString(issues), pass + "/" + file));
        System.out.println("  native " + pass + "/" + file + (issues == 0 ? "" : "  issues " + issues));
    }

    private void sizes(String state) {
        for (int[] size : SIZES) capture(state, size[0], size[1], 1);
    }

    private static void write(WritableImage image, File file) {
        file.getParentFile().mkdirs();
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        BufferedImage png = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var reader = image.getPixelReader();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) png.setRGB(x, y, reader.getArgb(x, y));
        try {
            ImageIO.write(png, "png", file);
        } catch (IOException error) { throw new AssertionError(error); }
    }

    private int inspect(String where, int w, int h) {
        int issues = 0;
        for (Node n : root().lookupAll("*")) {
            if (!shown(n) || scrolled(n)) continue;
            if (n instanceof Labeled l && l.getText() != null && !l.getText().isBlank()) {
                for (Node child : l.getChildrenUnmodifiable()) {
                    if (child instanceof Text t && t.getText() != null && !t.getText().equals(l.getText())
                            && t.getText().contains(l.getEllipsisString()) && !l.getText().contains(l.getEllipsisString())) {
                        findings.add(pass + " | " + where + " | truncated text | \"" + l.getText().replace('\n', ' ') + "\" shows \""
                                + t.getText().replace('\n', ' ') + "\"");
                        issues++;
                    }
                }
            }
            if (n instanceof ButtonBase || n.getStyleClass().contains("tile")) {
                if (n.getParent() != null && "legend".equals(n.getParent().getId())) continue;
                Bounds b = n.localToScene(n.getLayoutBounds());
                if (b.getMinX() < -1 || b.getMinY() < -1 || b.getMaxY() > h + 1 || b.getMaxX() > w + 1) {
                    findings.add(pass + " | " + where + " | outside window | " + describe(n) + " " + Math.round(b.getMinX()) + ","
                            + Math.round(b.getMinY()) + " " + Math.round(b.getWidth()) + "x" + Math.round(b.getHeight()));
                    issues++;
                }
            }
        }
        return issues;
    }

    private static String describe(Node n) {
        if (n instanceof Labeled l && l.getText() != null && !l.getText().isBlank()) return n.getClass().getSimpleName() + " \"" + l.getText() + "\"";
        return n.getClass().getSimpleName() + (n.getId() == null ? "" : "#" + n.getId()) + n.getStyleClass();
    }

    // ------------------------------------------------------------------ matches

    private static KeyCode keyFor(Game.Action action) {
        return switch (action) {
            case POWER -> KeyCode.P;
            case ROLL -> KeyCode.R;
            case MOVE -> KeyCode.M;
            case BRAKE -> KeyCode.B;
            case PLAY_CARD, TRADE_CARD -> KeyCode.T;
        };
    }

    private GameController open(Rules rules, Difficulty level, long seed, MonsterClass hero, MonsterClass rival,
                                Role team, boolean rivalOpens, String first, String second) throws Exception {
        var options = new MatchOptions(team, hero, rival, level, rivalOpens, rules, first, second);
        fx(() -> {
            try {
                new GameController(stage, new Game(Content.load(), options.setup(seed)), options, seed * 31 + 7);
            } catch (IOException error) { throw new AssertionError(error); }
        });
        await(() -> controller() != null && !controller().resolving());
        return controller();
    }

    /** One human decision, chosen by an advisor and entered with the keyboard (cards through the hand dialog). */
    private Game.Action humanStep(ComputerPlayer advisor) throws Exception {
        var decision = on(() -> advisor.prepare(controller().game()));
        Game.Action action = decision.decide();
        var c = controller();
        int before = on(() -> c.snapshot().actions().size());
        if (action == Game.Action.PLAY_CARD || action == Game.Action.TRADE_CARD) {
            fx(() -> key(KeyCode.T));
            await(this::dialogOpen, 5000);
            fx(() -> {
                if (action == Game.Action.PLAY_CARD) click("Play card");
                else startsWith("Trade +").fire();
            });
        } else {
            fx(() -> key(keyFor(action)));
        }
        await(() -> controller() != c || c.snapshot().actions().size() > before || c.game().getWinner() != null, 10_000);
        return action;
    }

    private record Outcome(String winner, int turns, int commands, double seconds, String moments) {}

    /** Plays until the result screen, entering human decisions; the computer plays its own seat. */
    private Outcome finish(GameController c, String label, boolean shoot) throws Exception {
        var advisor = ComputerPlayer.create(Difficulty.MEDIUM, 99, Budget.INTERACTIVE);
        long started = System.nanoTime();
        int commands = 0;
        Set<String> shot = new HashSet<>();
        while (true) {
            await(() -> controller() != c || c.game().getWinner() != null || ready() || (shoot && c.resolving()), 120_000);
            if (controller() != c || c.game().getWinner() != null) break;
            if (shoot && c.resolving()) {
                moment(c, label, shot);
                Thread.sleep(40);
                continue;
            }
            if (shoot) {
                int turn = on(() -> c.game().getTurnNumber());
                int gap = on(() -> Math.abs(c.game().getPlayer().getPosition() - c.game().getOpponent().getPosition()));
                if (turn >= 24 && shot.add("mid")) fx(() -> sizes(label + "-mid"));
                if (turn >= 10 && gap <= 1 && shot.add("crowded")) fx(() -> sizes(label + "-crowded"));
            }
            humanStep(advisor);
            commands++;
        }
        await(() -> visibleText("Play again"), 120_000);
        double seconds = (System.nanoTime() - started) / 1e9;
        var game = c.game();
        int all = c.snapshot().actions().size();
        return new Outcome(c.seatName(game.getWinner()) + " (" + game.getWinner().getMonster().type() + ")",
                game.getTurnNumber(), all, seconds, String.join(" ", shot));
    }

    /** Captures a card reveal and a power effect while they play. */
    private void moment(GameController c, String label, Set<String> shot) throws Exception {
        fx(() -> {
            Node toast = root().lookup("#event");
            if (toast == null || !toast.isVisible()) return;
            // A card is shown once it has flipped and its effect is written; other effects once fully faded in.
            boolean card = toast.getPseudoClassStates().contains(PseudoClass.getPseudoClass("card"))
                    && toast.lookupAll(".secondary").stream().anyMatch(n -> n.isManaged() && !((Labeled) n).getText().isEmpty());
            if (toast.getOpacity() < .98) return;
            boolean power = false;
            var events = c.record().events();
            for (int i = events.size() - 1; i >= 0; i--) {
                var kind = events.get(i).kind();
                if (kind == GameEvent.Kind.POWER) { power = true; break; }
                if (kind == GameEvent.Kind.ROLL || kind == GameEvent.Kind.MOVE || kind == GameEvent.Kind.TURN) break;
            }
            if (card && shot.add("card")) {
                capture(label + "-card-reveal", 1280, 720, 1);
                capture(label + "-card-reveal", 1920, 1080, 1);
            } else if (!card && power && shot.add("power")) {
                capture(label + "-power", 1280, 720, 1);
                capture(label + "-power", 1440, 900, 1);
            }
        });
    }

    private void matches() throws Exception {
        record Plan(String name, Rules rules, Difficulty level, long seed, MonsterClass hero, MonsterClass rival, Role team, boolean rivalOpens) {}
        var plans = List.of(
                new Plan("classic-local", Rules.CLASSIC, null, 11_001, MonsterClass.DASHER, MonsterClass.SCHEMER, Role.SCARER, false),
                new Plan("classic-easy", Rules.CLASSIC, Difficulty.EASY, 11_002, MonsterClass.DYNAMO, MonsterClass.DASHER, Role.LAUGHER, false),
                new Plan("strategy-local", Rules.STRATEGY, null, 11_003, MonsterClass.SCHEMER, MonsterClass.MULTITASKER, Role.LAUGHER, true),
                new Plan("strategy-medium", Rules.STRATEGY, Difficulty.MEDIUM, 11_004, MonsterClass.MULTITASKER, MonsterClass.DYNAMO, Role.SCARER, false),
                new Plan("quick-local", Rules.QUICK, null, 11_005, MonsterClass.DYNAMO, MonsterClass.DASHER, Role.SCARER, false),
                new Plan("quick-hard", Rules.QUICK, Difficulty.HARD, 11_006, MonsterClass.DASHER, MonsterClass.MULTITASKER, Role.LAUGHER, true),
                new Plan("classic-hard", Rules.CLASSIC, Difficulty.HARD, 11_007, MonsterClass.SCHEMER, MonsterClass.DYNAMO, Role.SCARER, true));
        Path csv = output.toPath().resolve("matches.csv");
        if (!Files.exists(csv)) Files.writeString(csv, "match,mode,opponent,seed,player 1,winner,turns,commands,seconds,pace,duplicate check\n");
        String only = getParameters().getRaw().size() > 3 ? getParameters().getRaw().get(3) : null;
        for (Plan plan : plans) {
            if (only != null && !plan.name().startsWith(only)) continue;
            var c = open(plan.rules(), plan.level(), plan.seed(), plan.hero(), plan.rival(), plan.team(), plan.rivalOpens(),
                    plan.level() == null ? "Ana" : "", plan.level() == null ? "Ben" : "");
            System.out.println("match " + plan.name());
            var outcome = finish(c, plan.name(), plan.name().equals("classic-local") || plan.name().startsWith("strategy-medium")
                    || plan.name().equals("quick-hard"));
            boolean consistent = replayMatches(c);
            fx(() -> capture(plan.name() + "-result", 1366, 768, 1));
            String line = String.join(",", plan.name(), plan.rules().title(), plan.level() == null ? "two local seats" : plan.level().displayName(),
                    Long.toString(plan.seed()), c.seatName(c.firstSeat()), outcome.winner(), Integer.toString(outcome.turns()),
                    Integer.toString(outcome.commands()), "%.1f".formatted(outcome.seconds()), Settings.CURRENT.pace.toString(),
                    consistent ? "events replay exactly" : "MISMATCH");
            Files.writeString(csv, line + "\n", StandardOpenOption.APPEND);
            System.out.println("  " + line);
            check(consistent, plan.name() + ": recorded events equal a fresh replay of the accepted commands");
        }
    }

    /** No duplicated or lost events: replaying the accepted commands reproduces the record exactly. */
    private boolean replayMatches(GameController c) throws Exception {
        var saved = on(c::snapshot);
        Game replay = new Game(Content.load(), saved.setup());
        List<GameEvent> events = new ArrayList<>();
        for (Game.Action action : saved.actions()) {
            var result = replay.submit(replay.command(action));
            if (!result.accepted()) return false;
            events.addAll(result.events());
        }
        return events.equals(on(() -> List.copyOf(c.record().events()))) && replay.state().equals(on(() -> c.game().state()));
    }

    // ------------------------------------------------------------------ tour

    private void tour() throws Exception {
        Settings.CURRENT.reduced = true;   // screens are captured settled; the match below animates
        fx(() -> new game.gui.view.StartView(stage));
        fx(() -> {
            sizes("home-first");
            capture("home-first", 1440, 900, 2);
            click("Credits");
            sizes("credits");
            click("Home");
            click("How to play");
            sizes("help");
            click("More details");
            sizes("help-details");
            click("Board legend");
            sizes("help-legend");
            click("Back");
            click("Back");
            click("Back");
            click("Learn to Play");
            sizes("learn");
            click("Home");
            click("Settings");
            sizes("settings");
            click("Back");
            click("Statistics");
            sizes("statistics-empty");
            click("Back");
            click("Achievements");
            sizes("achievements-empty");
            click("Back");
            click("Play");
            sizes("setup-classic");
        });
        for (String mode : List.of("Strategy", "Quick Match")) {
            fx(() -> {
                var pick = root().lookupAll("*").stream().filter(n -> n instanceof ToggleButton t && t.getText() != null
                        && t.getText().startsWith(mode.split(" ")[0])).findFirst().orElseThrow();
                ((ToggleButton) pick).fire();
                capture("setup-" + mode.split(" ")[0].toLowerCase(), 1280, 720, 1);
                capture("setup-" + mode.split(" ")[0].toLowerCase(), 1920, 1080, 1);
            });
        }
        fx(() -> {
            click("Local two-player");
            capture("setup-local", 1280, 720, 1);
            capture("setup-local", 1366, 768, 1);
            click("Home");
        });
        // A Classic match against Medium: fresh, pause, cell details, hand-off to Home and Continue.
        var c = open(Rules.CLASSIC, Difficulty.MEDIUM, 64, MonsterClass.DASHER, MonsterClass.MULTITASKER, Role.SCARER, false, "", "");
        fx(() -> {
            sizes("match-fresh");
            key(KeyCode.ESCAPE);
            sizes("pause");
            key(KeyCode.ESCAPE);
            key(KeyCode.L);
            capture("match-legend", 1280, 720, 1);
            key(KeyCode.ESCAPE);
            key(KeyCode.C);
            capture("match-cards", 1280, 720, 1);
            key(KeyCode.ESCAPE);
        });
        var advisor = ComputerPlayer.create(Difficulty.MEDIUM, 3, Budget.INTERACTIVE);
        for (int i = 0; i < 6; i++) {
            await(() -> over() || ready());
            humanStep(advisor);
        }
        await(this::ready);
        fx(() -> {
            key(KeyCode.H);
            capture("match-history", 1280, 720, 1);
            key(KeyCode.ESCAPE);
            key(KeyCode.ESCAPE);
            click("Home");
            sizes("home-continue");
            click("Continue");
        });
        await(() -> controller() != null && controller() != c && controller().restored() && !controller().resolving());
        fx(() -> capture("continued", 1280, 720, 1));
        var resumed = controller();
        Settings.CURRENT.reduced = false;
        var outcome = finish(resumed, "tour", true);
        Settings.CURRENT.reduced = true;
        System.out.println("  tour match " + outcome);
        fx(() -> sizes("game-over"));
        fx(() -> {
            click("Home");
            click("Statistics");
            sizes("statistics");
            click("Back");
            click("Achievements");
            sizes("achievements");
            click("Back");
        });
        // A crowded late board: both racers within a cell, several statuses, many spent doors.
        Game busy = crowdedGame();
        var busyOptions = new MatchOptions(Role.SCARER, MonsterClass.SCHEMER, MonsterClass.DYNAMO, null, false, Rules.CLASSIC, "Ana", "Ben");
        fx(() -> new GameController(stage, busy, busyOptions, 1));
        await(() -> controller() != null && controller().game() == busy);
        fx(() -> {
            sizes("crowded");
            capture("crowded", 1080, 612, 1);
            key(KeyCode.ESCAPE);
            click("Home");
        });
        // Strategy hand and Quick fresh board.
        var s = open(Rules.STRATEGY, Difficulty.EASY, 5, MonsterClass.SCHEMER, MonsterClass.DASHER, Role.LAUGHER, false, "", "");
        fx(() -> {
            sizes("strategy-fresh");
            key(KeyCode.T);
            capture("strategy-hand", 1280, 720, 1);
            key(KeyCode.ESCAPE);
        });
        var q = open(Rules.QUICK, null, 6, MonsterClass.DYNAMO, MonsterClass.DASHER, Role.SCARER, false, "Ana", "Ben");
        fx(() -> sizes("quick-fresh"));
        // Real window sizes, the 2× display scale and fullscreen.
        var screen = Screen.getPrimary();
        System.out.printf("  screen %s scale %.1f%n", screen.getVisualBounds(), screen.getOutputScaleX());
        for (int[] size : SIZES) {
            fx(() -> {
                stage.setFullScreen(false);
                stage.setWidth(Math.min(size[0], screen.getVisualBounds().getWidth()));
                stage.setHeight(Math.min(size[1] + 28, screen.getVisualBounds().getHeight()));
            });
            Thread.sleep(500);
            fx(() -> nativeCapture("quick-window"));
        }
        fx(() -> stage.setFullScreen(true));
        Thread.sleep(1500);
        fx(() -> {
            check(stage.isFullScreen(), "fullscreen engages");
            nativeCapture("quick-fullscreen");
            capture("quick-hidpi", 1440, 900, 2);
            stage.setFullScreen(false);
        });
        Thread.sleep(1000);
        fx(() -> check(!stage.isFullScreen(), "fullscreen leaves"));
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("Home");
        });
    }

    /** Plays seeded headless matches until both racers share a cell late in the race with two or more statuses. */
    private static Game crowdedGame() throws IOException {
        var content = Content.load();
        for (long seed = 1; seed < 2000; seed++) {
            var options = new MatchOptions(Role.SCARER, MonsterClass.SCHEMER, MonsterClass.DYNAMO, null, false, Rules.CLASSIC, "Ana", "Ben");
            Game g = new Game(content, options.setup(seed));
            var ai = ComputerPlayer.create(Difficulty.EASY, seed, Budget.STANDARD);
            while (g.getWinner() == null && g.getTurnNumber() < 140) {
                g.submit(g.command(ai.choose(g)));
                var a = g.getPlayer();
                var b = g.getOpponent();
                int statuses = 0;
                for (var p : List.of(a, b))
                    statuses += (p.isShielded() ? 1 : 0) + (p.isFrozen() ? 1 : 0) + (p.isConfused() ? 1 : 0) + (p.getSpeedTurns() > 0 ? 1 : 0);
                if (g.getTurnNumber() >= 30 && g.getChoice() == null && g.getWinner() == null
                        && Math.abs(a.getPosition() - b.getPosition()) <= 1 && statuses >= 2) {
                    System.out.println("  crowded fixture seed " + seed + " turn " + g.getTurnNumber() + " cells "
                            + a.getPosition() + "/" + b.getPosition() + " statuses " + statuses);
                    return g;
                }
            }
        }
        throw new AssertionError("no crowded fixture found");
    }

    // ------------------------------------------------------------------ lessons

    private record Try(Lesson lesson, int scene, String name, KeyCode... keys) {}

    /** Every lesson by keyboard at normal speed: first a weaker answer where there is one, Try again, then the good one. */
    private void lessons() throws Exception {
        KeyCode r = KeyCode.R, m = KeyCode.M, b = KeyCode.B, p = KeyCode.P;
        var plan = List.of(
                new Try(Lesson.MOVING, 0, "retry", r, b), new Try(Lesson.MOVING, 0, "good", r, m),
                new Try(Lesson.MOVING, 1, "retry", r, m), new Try(Lesson.MOVING, 1, "good", r, b),
                new Try(Lesson.DOORS, 0, "retry", r, b), new Try(Lesson.DOORS, 0, "good", r, m),
                new Try(Lesson.DOORS, 1, "retry", r, m), new Try(Lesson.DOORS, 1, "good", r, b),
                new Try(Lesson.SPECIAL_CELLS, 0, "door", r, b), new Try(Lesson.SPECIAL_CELLS, 0, "good", r, m),
                new Try(Lesson.SPECIAL_CELLS, 1, "retry", r, m), new Try(Lesson.SPECIAL_CELLS, 1, "good", r, b),
                new Try(Lesson.CARDS, 0, "safe", r, b), new Try(Lesson.CARDS, 0, "good", r, m),
                new Try(Lesson.CARDS, 1, "retry", r, b), new Try(Lesson.CARDS, 1, "good", r, m),
                new Try(Lesson.CARDS, 2, "save", r, b), new Try(Lesson.CARDS, 2, "good", r, m),
                new Try(Lesson.POWERS, 0, "retry", r, m), new Try(Lesson.POWERS, 0, "good", p, r, m),
                new Try(Lesson.POWERS, 1, "retry", p, r), new Try(Lesson.POWERS, 1, "good", r),
                new Try(Lesson.WINNING, 0, "retry", r, b), new Try(Lesson.WINNING, 0, "good", r, m, r),
                new Try(Lesson.WINNING, 1, "retry", p), new Try(Lesson.WINNING, 1, "good", r, m, r, m, r, r));
        Files.createDirectories(output.toPath().resolve(pass));
        fx(() -> {
            sizes("home-new");
            click("Learn to Play");
            capture("learn-new", 1280, 720, 1);
            ((ButtonBase) root().lookup("#lesson-MOVING")).fire();
        });
        StringBuilder log = new StringBuilder("lesson,scene,answer,good,seconds,text\n");
        Map<Lesson, Double> time = new EnumMap<>(Lesson.class);
        for (int i = 0; i < plan.size(); i++) {
            Try step = plan.get(i);
            await(() -> controller() != null && controller().lesson() != null && controller().lesson().lesson() == step.lesson()
                    && controller().lesson().scene() == step.scene() && controller().lesson().feedback() == null && ready());
            var c = controller();
            var run = on(c::lesson);
            String shot = "lesson-" + (step.lesson().ordinal() + 1) + "-" + (step.scene() + 1);
            long started = System.nanoTime();
            if (step.name().equals("good")) fx(() -> capture(shot + "-start", 1280, 720, 1));
            for (KeyCode k : step.keys()) {
                await(() -> ready() && c.lesson().feedback() == null);
                if (step.name().equals("good") && on(() -> c.game().getChoice() != null && c.game().getTurnNumber() == 1))
                    fx(() -> { capture(shot + "-choice", 1280, 720, 1); capture(shot + "-choice", 1080, 612, 1); });
                fx(() -> key(k));
            }
            await(() -> run.feedback() != null && !c.resolving());
            double seconds = (System.nanoTime() - started) / 1e9;
            if (step.name().equals("good")) time.merge(step.lesson(), seconds, Double::sum);
            log.append(step.lesson()).append(',').append(step.scene() + 1).append(',').append(step.name()).append(',')
                    .append(run.feedback().good()).append(',').append("%.1f".formatted(seconds)).append(",\"")
                    .append(run.text().replace('\n', ' ')).append("\"\n");
            fx(() -> {
                check(visibleText(run.text()), step.lesson() + " " + (step.scene() + 1) + " " + step.name() + " explains itself");
                check(!step.name().equals("good") || run.feedback().good(), "  and the good answer is praised");
                capture(shot + "-" + step.name(), 1280, 720, 1);
                for (KeyCode k : List.of(KeyCode.R, KeyCode.M, KeyCode.B, KeyCode.P)) key(k);
                check(controller() == c, "game keys do nothing after the outcome");
            });
            boolean last = i == plan.size() - 1;
            boolean again = !last && plan.get(i + 1).lesson() == step.lesson() && plan.get(i + 1).scene() == step.scene();
            fx(() -> key(again ? KeyCode.A : KeyCode.N));
        }
        Files.writeString(output.toPath().resolve("lessons.csv"), log);
        System.out.println("  seconds of play per lesson, without reading: " + time);
        for (var entry : time.entrySet()) check(entry.getValue() < 45, entry.getKey() + " plays in " + Math.round(entry.getValue()) + " s");
        fx(() -> {
            check(visibleText("All six lessons done"), "the list shows all six done");
            check(Settings.CURRENT.lessons.size() == 6, "progress is stored");
            sizes("learn-done");
            ((ButtonBase) root().lookup("#lesson-POWERS")).fire();
        });
        await(this::ready);
        fx(() -> {
            check(controller().lesson().lesson() == Lesson.POWERS, "a finished lesson replays from the list");
            click("Skip lesson");
        });
        await(this::ready);
        fx(() -> {
            check(controller().lesson().lesson() == Lesson.WINNING, "Skip opens the next lesson");
            key(KeyCode.ESCAPE);
            capture("lesson-paused", 1280, 720, 1);
            click("All lessons");
            check(root().lookup("#learn") != null, "the pause menu returns to the list");
            click("Practice match against Easy");
        });
        practice();
        Settings.CURRENT.flush();
        check(new Settings(game.progress.Storage.home().resolve("playback.properties")).lessons.size() == 6, "progress is on disk");
    }

    private void practice() throws Exception {
        await(() -> controller() != null && controller().practice() && ready());
        var c = controller();
        fx(() -> {
            sizes("practice");
            check(visibleText("Press N when you want a hint."), "no hint before it is asked for");
            check(!c.canSave(), "practice is not saved");
            key(KeyCode.N);
            check(!visibleText("Press N when you want a hint."), "N shows a hint");
            capture("practice-hint", 1280, 720, 1);
        });
        boolean costly = false, choice = false;
        var advisor = ComputerPlayer.create(Difficulty.MEDIUM, 99, Budget.INTERACTIVE);
        while (true) {
            await(() -> c.game().getWinner() != null || ready(), 120_000);
            if (c.game().getWinner() != null) break;
            if (!costly) {
                var pending = on(() -> c.game().getChoice());
                if (pending != null) {
                    if (!choice) {
                        fx(() -> { key(KeyCode.N); capture("practice-choice-hint", 1280, 720, 1); });
                        choice = true;
                    }
                    Game.Action bad = on(() -> List.of(Game.Action.MOVE, Game.Action.BRAKE).stream()
                            .filter(a -> game.ai.Coach.costly(c.game(), a) != null).findFirst().orElse(null));
                    if (bad != null) {
                        fx(() -> key(keyFor(bad)));
                        await(() -> !c.resolving());
                        fx(() -> {
                            check(visibleText("That was costly"), "a costly move is explained");
                            capture("practice-costly", 1280, 720, 1);
                        });
                        costly = true;
                        continue;
                    }
                }
            }
            humanStep(advisor);
        }
        await(() -> visibleText("Practice again"));
        fx(() -> {
            check(visibleText("Practice matches are not counted"), "the result says it is not counted");
            check(game.progress.Profile.load().played() == 0, "statistics are untouched");
            sizes("practice-result");
            click("Practice again");
        });
        await(() -> controller() != c && ready());
        fx(() -> {
            click("Turn hints off");
            check(root().lookup("#coach") == null && !Settings.CURRENT.practiceHints, "hints turn off");
            capture("practice-no-hints", 1280, 720, 1);
            key(KeyCode.ESCAPE);
            click("Home");
        });
    }

    // ------------------------------------------------------------------ stress

    private int accepted(GameController c) throws Exception { return on(() -> c.snapshot().actions().size()); }

    private void stress() throws Exception {
        Settings.CURRENT.pace = Settings.Pace.NORMAL;
        Settings.CURRENT.reduced = false;
        // Keyboard-only navigation from Home: Tab reaches every control and Enter starts a match.
        fx(() -> {
            Set<String> reached = new LinkedHashSet<>();
            for (int i = 0; i < 14; i++) {
                tab(false);
                Node focus = stage.getScene().getFocusOwner();
                if (focus instanceof Labeled l) reached.add(l.getText());
            }
            System.out.println("  tab order " + reached);
            check(reached.containsAll(List.of("Play", "Learn to Play", "How to play", "Statistics", "Achievements", "Settings", "Credits", "Exit")),
                    "Tab reaches every Home control");
            while (!(stage.getScene().getFocusOwner() instanceof Labeled l && "Play".equals(l.getText()))) tab(false);
            stage.toFront();
            stage.requestFocus();
        });
        Thread.sleep(400);
        fx(() -> {
            var owner = stage.getScene().getFocusOwner();
            // :focused styling needs a focused window; another application in front hides every ring.
            if (stage.isFocused()) check(owner.isFocused() && owner.getPseudoClassStates().stream()
                    .anyMatch(p -> p.getPseudoClassName().equals("focused")), "the focused Play button carries the focus style");
            else System.out.println("  window not focused by the OS: focus ring not visible in this capture");
            capture("keyboard-home-focus", 1280, 720, 1);
            key(KeyCode.ENTER);
            check(root().lookup(".setup") != null, "Enter on Play opens setup");
            capture("keyboard-setup-focus", 1280, 720, 1);
            key(KeyCode.ESCAPE);
            check(visibleText("Statistics"), "Escape returns from setup to Home");
        });

        var c = open(Rules.CLASSIC, null, 4242, MonsterClass.DYNAMO, MonsterClass.SCHEMER, Role.SCARER, false, "Ana", "Ben");
        // Rapid repeated clicks on Roll: one command.
        fx(() -> {
            var roll = startsWith("Roll");
            for (int i = 0; i < 25; i++) roll.fire();
        });
        check(accepted(c) == 1, "25 rapid Roll clicks are one command");
        // Keys during the animation: refused, nothing queued.
        fx(() -> {
            for (KeyCode k : List.of(KeyCode.R, KeyCode.M, KeyCode.B, KeyCode.P, KeyCode.T)) key(k);
        });
        check(accepted(c) == 1, "input during the animation is refused");
        await(this::ready);
        // A held key repeats KEY_PRESSED without release: one command.
        fx(() -> {
            if (c.game().getChoice() != null) key(KeyCode.M);
        });
        await(this::ready);
        int before = accepted(c);
        fx(() -> {
            for (int i = 0; i < 20; i++) press(KeyCode.R);
            root().fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", KeyCode.R, false, false, false, false));
        });
        check(accepted(c) == before + 1, "a held R key rolls once");
        await(this::ready);
        // Illegal actions: Move or Brake with no choice, Power without energy.
        fx(() -> {
            if (c.game().getChoice() != null) key(KeyCode.B);
        });
        await(this::ready);
        before = accepted(c);
        var stateBefore = on(() -> c.game().state());
        fx(() -> {
            key(KeyCode.M);
            key(KeyCode.B);
            if (!c.game().can(Game.Action.POWER)) key(KeyCode.P);
            key(KeyCode.T);
        });
        check(accepted(c) == before && on(() -> c.game().state()).equals(stateBefore), "illegal Move, Brake, Power and card keys change nothing");
        check(!dialogOpen(), "no error dialog for refused keys");
        // Interrupted animation: pause mid-roll, wait, resume; skip; settings changed during the pause.
        fx(() -> key(KeyCode.R));
        await(c::resolving, 2000);
        fx(() -> key(KeyCode.ESCAPE));
        check(on(this::dialogOpen), "Escape pauses mid-animation");
        Thread.sleep(1200);
        check(on(c::resolving), "the paused animation waits");
        fx(() -> {
            click("Settings");
            ((CheckBox) root().lookupAll(".check-box").stream().filter(n -> ((CheckBox) n).getText().equals("Reduced motion"))
                    .findFirst().orElseThrow()).fire();
            click("Back");
            click("Resume");
        });
        await(() -> !c.resolving(), 3000);
        check(Settings.CURRENT.reduced, "reduced motion switched on mid-turn finishes the beat at once");
        fx(() -> {
            if (c.game().getChoice() != null) key(KeyCode.M);
        });
        await(this::ready);
        Settings.CURRENT.reduced = false;
        Settings.CURRENT.pace = Settings.Pace.EXPRESS;
        fx(() -> key(KeyCode.R));
        long fast = System.nanoTime();
        await(() -> !c.resolving() || over());
        System.out.printf("  express roll settled in %.0f ms%n", (System.nanoTime() - fast) / 1e6);
        Settings.CURRENT.pace = Settings.Pace.NORMAL;
        fx(() -> {
            if (c.game().getChoice() != null) key(KeyCode.M);
        });
        await(c::resolving, 2000);
        fx(() -> {
            for (int i = 0; i < 6; i++) key(KeyCode.F);
        });
        check(!on(c::resolving), "F skips the animation; repeated F is harmless");
        await(this::ready);
        // Mute toggles live.
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("Settings");
            boolean was = Settings.CURRENT.muted;
            startsWith(was ? "Unmute" : "Mute").fire();
            check(Settings.CURRENT.muted != was, "mute toggles from the pause settings");
            startsWith(Settings.CURRENT.muted ? "Unmute" : "Mute").fire();
            click("Back");
            click("Resume");
        });
        // Repeated Escape: pause and resume alternate, never two dialogs.
        fx(() -> {
            for (int i = 0; i < 9; i++) key(KeyCode.ESCAPE);
            check(root().lookupAll(".curtain").size() == 1, "nine Escapes leave exactly one pause dialog");
            key(KeyCode.ESCAPE);
        });
        check(replayMatches(c), "no duplicated events after the stress sequence");

        // Stale decisions: restart while Hard is thinking, then return Home while it thinks.
        var h = open(Rules.CLASSIC, Difficulty.HARD, 77, MonsterClass.DASHER, MonsterClass.DYNAMO, Role.SCARER, true, "", "");
        check(on(h::isComputerTurn), "Hard opens");
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("Restart match");
        });
        var restarted = controller();
        check(restarted != h, "restart builds a new match");
        Thread.sleep(2500);
        check(accepted(h) == 0, "the abandoned match received no computer action");
        int moves = accepted(restarted);
        check(replayMatches(restarted), "the new match holds only its own decisions");
        fx(() -> {
            key(KeyCode.ESCAPE);
            click("Home");
        });
        Thread.sleep(2500);
        check(on(() -> restarted.snapshot().actions().size()) == moves, "a match left for Home stops thinking");

        // Rematches and menu returns: no progressive slowdown.
        Settings.CURRENT.reduced = true;
        List<Long> times = new ArrayList<>();
        Runtime rt = Runtime.getRuntime();
        long heapStart = 0;
        fx(() -> {
            if (!visibleText("Statistics")) new game.gui.view.StartView(stage);
        });
        List<Long> heap = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            long t0 = System.nanoTime();
            // Real routes only: Play again keeps the rematch on screen; from Home the match starts through setup.
            if (on(() -> visibleText("Statistics"))) {
                var previous = controller();
                fx(() -> {
                    click("Play");
                    startsWith("Quick").fire();
                    click("Local two-player");
                    click("Start match");
                });
                await(() -> controller() != previous && !controller().resolving());
            }
            var m = controller();
            var advisor = ComputerPlayer.create(Difficulty.EASY, i, Budget.INTERACTIVE);
            while (true) {
                await(() -> over() || ready());
                if (over()) break;
                humanStep(advisor);
            }
            await(() -> visibleText("Play again"));
            System.out.println("  cycle " + i + " finished on turn " + m.game().getTurnNumber() + " after "
                    + m.snapshot().actions().size() + " commands");
            final int cycle = i;
            fx(() -> click(cycle % 2 == 0 ? "Play again" : "Home"));
            if (cycle % 2 == 0) await(() -> controller() != m && !controller().resolving());
            times.add((System.nanoTime() - t0) / 1_000_000);
            if (i % 5 == 4) {
                for (int g = 0; g < 3; g++) {
                    System.gc();
                    Thread.sleep(150);
                }
                heap.add((rt.totalMemory() - rt.freeMemory()) / 1_048_576);
                if (i == 4 || i == 29) histogram("histogram-cycle-" + (i + 1) + ".txt");
                if (heapStart == 0) heapStart = heap.get(0) * 1_048_576;
            }
        }
        System.gc();
        Thread.sleep(300);
        long heapEnd = rt.totalMemory() - rt.freeMemory();
        System.out.println("  rematch cycle ms " + times + " heap after GC every 5 cycles " + heap + " MiB");
        Files.writeString(output.toPath().resolve("rematch-cycles.txt"), "ms per full Quick match cycle (reduced motion, 30 cycles, "
                + "alternating Play again and Home): " + times + "\nheap after GC every 5 cycles, MiB: " + heap + "\n");
        long late = times.subList(20, 30).stream().mapToLong(Long::longValue).sum();
        long early = times.subList(0, 10).stream().mapToLong(Long::longValue).sum();
        check(late < early * 2, "no progressive slowdown over 30 match cycles (" + early + " ms -> " + late + " ms per 10)");
        check(heap.get(heap.size() - 1) < heap.get(0) + 64, "heap stays bounded across 30 match cycles " + heap);
        Settings.CURRENT.reduced = false;
        fx(() -> {
            if (!visibleText("Statistics")) {
                key(KeyCode.ESCAPE);
                if (dialogOpen()) click("Home");
                else click("Home");
            }
        });
    }

    /** Live-object class histogram of this process, for leak hunting. */
    private void histogram(String file) {
        try {
            var server = java.lang.management.ManagementFactory.getPlatformMBeanServer();
            var name = new javax.management.ObjectName("com.sun.management:type=DiagnosticCommand");
            String text = (String) server.invoke(name, "gcClassHistogram", new Object[]{null},
                    new String[]{String[].class.getName()});
            Files.write(output.toPath().resolve(file), text.lines().limit(70).toList());
        } catch (Exception error) {
            System.out.println("  histogram unavailable: " + error);
        }
    }

    private long labels() throws Exception {
        for (int g = 0; g < 3; g++) {
            System.gc();
            Thread.sleep(120);
        }
        var server = java.lang.management.ManagementFactory.getPlatformMBeanServer();
        var name = new javax.management.ObjectName("com.sun.management:type=DiagnosticCommand");
        String text = (String) server.invoke(name, "gcClassHistogram", new Object[]{null}, new String[]{String[].class.getName()});
        for (String type : List.of("game.gui.view.GameView ", "game.gui.controller.GameController ", "game.engine.Game ",
                "game.gui.controller.MatchRecord ", "javafx.scene.control.Tooltip ", "game.gui.factory.RaceBoard ",
                "javafx.scene.Scene ", "javafx.stage.Stage "))
            text.lines().filter(l -> l.contains(" " + type)).findFirst()
                    .ifPresent(l -> System.out.print("[" + type.trim().replaceAll(".*\\.", "") + " " + l.trim().split("\\s+")[1] + "] "));
        System.out.println();
        return text.lines().filter(l -> l.trim().endsWith("javafx.scene.control.Label (javafx.controls@21.0.11)"))
                .mapToLong(l -> Long.parseLong(l.trim().split("\\s+")[1])).sum();
    }

    /** Which navigation retains old screens: live Label count after 10 repetitions of one route. */
    private void leak() throws Exception {
        Settings.CURRENT.reduced = true;
        Map<String, Callable<Void>> routes = new LinkedHashMap<>();
        routes.put("home", () -> { fx(() -> new game.gui.view.StartView(stage)); return null; });
        routes.put("setup", () -> { fx(() -> { click("Play"); click("Home"); }); return null; });
        routes.put("settings", () -> { fx(() -> { click("Settings"); click("Back"); }); return null; });
        routes.put("open-home", () -> {
            open(Rules.QUICK, null, 5, MonsterClass.DASHER, MonsterClass.DYNAMO, Role.SCARER, false, "", "");
            fx(() -> { key(KeyCode.ESCAPE); click("Home"); });
            return null;
        });
        routes.put("finish-home", () -> {
            var m = open(Rules.QUICK, null, 5, MonsterClass.DASHER, MonsterClass.DYNAMO, Role.SCARER, false, "", "");
            var advisor = ComputerPlayer.create(Difficulty.EASY, 1, Budget.INTERACTIVE);
            while (true) {
                await(() -> over() || ready());
                if (over()) break;
                humanStep(advisor);
            }
            await(() -> visibleText("Play again"));
            fx(() -> click("Home"));
            return null;
        });
        for (var route : routes.entrySet()) {
            route.getValue().call();
            long before = labels();
            for (int i = 0; i < 10; i++) route.getValue().call();
            long after = labels();
            System.out.println("  leak " + route.getKey() + ": live labels " + before + " -> " + after);
        }
    }

    // ------------------------------------------------------------------ crash and recovery

    private void crash() throws Exception {
        Settings.CURRENT.reduced = true;
        var c = open(Rules.STRATEGY, Difficulty.HARD, 1111, MonsterClass.SCHEMER, MonsterClass.DASHER, Role.LAUGHER, false, "", "");
        var advisor = ComputerPlayer.create(Difficulty.MEDIUM, 5, Budget.INTERACTIVE);
        for (int i = 0; i < 14; i++) {
            await(() -> over() || ready());
            humanStep(advisor);
        }
        while (true) {
            await(() -> over() || ready() || (c.isComputerTurn() && !c.resolving()), 60_000);
            if (on(() -> c.isComputerTurn() && !c.resolving())) break;
            humanStep(advisor);
        }
        GameController.flushSaves();
        var saved = SavedMatch.load();
        check(saved.available(), "an autosave exists before the crash");
        Files.writeString(output.toPath().resolve("crash-state.txt"), saved.match().state().toString());
        System.out.println("  halting during the computer turn at " + saved.match().label());
        Runtime.getRuntime().halt(0);
    }

    private void recover() throws Exception {
        String saved = Files.readString(output.toPath().resolve("crash-state.txt"));
        fx(() -> {
            check(!root().lookup("#continue").isDisabled(), "Continue is offered after the crash");
            capture("home-after-crash", 1280, 720, 1);
            click("Continue");
        });
        await(() -> controller() != null && controller().restored());
        check(on(() -> controller().game().state().toString()).equals(saved), "the crashed match resumes at its last autosave");
        var c = controller();
        var outcome = finish(c, "recovered", false);
        check(replayMatches(c), "the recovered match replays exactly");
        System.out.println("  recovered match " + outcome);
    }

    // ------------------------------------------------------------------ entry

    private void run() throws Exception {
        var args = getParameters().getRaw();
        String phase = args.get(1);
        if (args.size() > 2) pass = args.get(2);
        switch (phase) {
            case "tour" -> tour();
            case "lessons" -> lessons();
            case "matches" -> matches();
            case "stress" -> stress();
            case "crash" -> crash();
            case "recover" -> recover();
            case "leak" -> leak();
            default -> throw new IllegalArgumentException(phase);
        }
        Files.write(output.toPath().resolve(phase + "-" + pass + "-findings.txt"), findings);
        Path m = output.toPath().resolve("capture-matrix.csv");
        if (!Files.exists(m)) Files.writeString(m, "pass,state,size,scale,surface,automatic issues,file\n");
        Files.write(m, matrix, StandardOpenOption.APPEND);
        System.out.println("PASS " + phase + " " + pass + " checks=" + checks + " findings=" + findings.size());
    }

    @Override public void start(Stage stage) {
        this.stage = stage;
        output = new File(getParameters().getRaw().get(0));
        output.mkdirs();
        Settings.CURRENT.muted = true;
        Settings.CURRENT.reduced = false;
        Settings.CURRENT.pace = Settings.Pace.NORMAL;
        new Main().start(stage);
        Thread worker = new Thread(() -> {
            try {
                run();
                Platform.exit();
            } catch (Throwable failure) {
                failure.printStackTrace();
                try {
                    Files.write(output.toPath().resolve("failure-findings.txt"), findings);
                } catch (IOException ignored) { }
                System.exit(1);
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    public static void main(String[] args) { launch(args); }
}
