package game.gui;

import game.ai.ComputerPlayer;
import game.ai.Difficulty;
import game.engine.*;
import game.gui.controller.MatchOptions;
import game.gui.factory.RaceBoard;
import game.gui.view.ProgressViews;
import game.gui.view.SetupView;
import game.gui.view.StartView;
import game.progress.Lesson;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Labeled;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Goal 10: JavaFX smoke tests that need a toolkit but never show a window. They build the real
 * screens and the real board in an unshown stage, so they also run inside {@code mvn verify}. On a
 * machine without a display (a Linux CI runner without X or Wayland) they are skipped, and the
 * native walk-through drivers under docs remain the end-to-end desktop checks.
 * {@code -Ddoorwayderby.fxSmoke=false} skips them explicitly.
 */
class FxSmokeTest {
    private static boolean toolkit;

    @BeforeAll static void startToolkit() throws Exception {
        boolean linux = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
        boolean display = !linux || System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null;
        if (!display || "false".equals(System.getProperty("doorwayderby.fxSmoke"))) return;
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
        } catch (IllegalStateException alreadyRunning) {
            ready.countDown();
        } catch (RuntimeException | UnsatisfiedLinkError unavailable) {
            return;
        }
        Platform.setImplicitExit(false);
        toolkit = ready.await(20, TimeUnit.SECONDS);
    }

    private static <T> T fx(java.util.concurrent.Callable<T> action) throws Exception {
        assumeTrue(toolkit, "no JavaFX display available");
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(60, TimeUnit.SECONDS);
    }

    private static long buttons(Stage stage) {
        return stage.getScene().getRoot().lookupAll("*").stream().filter(ButtonBase.class::isInstance).count();
    }

    @Test void everyScreenBuildsInOneSceneWithoutLeakingRoots() throws Exception {
        fx(() -> {
            Stage stage = new Stage();
            new StartView(stage);
            var scene = stage.getScene();
            assertNotNull(scene);
            assertTrue(buttons(stage) >= 4, "home offers its actions");
            AtomicReference<Node> home = new AtomicReference<>(scene.getRoot());
            new SetupView(stage, MatchOptions.defaults());
            assertSame(scene, stage.getScene(), "navigation keeps one scene, so size and fullscreen survive");
            assertNotSame(home.get(), scene.getRoot());
            StartView.instructions(stage, Rules.STRATEGY, () -> new StartView(stage));
            ProgressViews.statistics(stage, () -> new StartView(stage));
            ProgressViews.achievements(stage, () -> new StartView(stage));
            for (int i = 0; i < 20; i++) {
                new StartView(stage);
                new SetupView(stage, MatchOptions.defaults());
            }
            assertSame(scene, stage.getScene());
            assertNull(home.get().getScene(), "an old screen is detached from the scene");
            return null;
        });
    }

    private static boolean shows(Stage stage, String text) {
        return stage.getScene().getRoot().lookupAll("*").stream()
                .anyMatch(n -> n instanceof Labeled l && l.getText() != null && l.getText().contains(text));
    }

    private static ButtonBase named(Stage stage, String text) {
        return stage.getScene().getRoot().lookupAll("*").stream().filter(n -> n instanceof ButtonBase b && text.equals(b.getText()))
                .map(ButtonBase.class::cast).findFirst().orElseThrow(() -> new AssertionError("no button " + text));
    }

    @Test void learnToPlayIsAlwaysOnHomeWhateverWasDone() throws Exception {
        fx(() -> {
            var before = Settings.CURRENT.lessons;
            Stage stage = new Stage();
            for (Set<Lesson> done : List.of(Set.<Lesson>of(), Set.of(Lesson.values()))) {
                Settings.CURRENT.lessons = done;
                new StartView(stage);
                assertFalse(named(stage, "Learn to Play").isDisabled());
            }
            named(stage, "Learn to Play").fire();
            assertTrue(shows(stage, "All six lessons done"));
            for (Lesson lesson : Lesson.values()) assertNotNull(stage.getScene().getRoot().lookup("#lesson-" + lesson.name()));
            assertTrue(shows(stage, "Practice match against Easy"));
            Settings.CURRENT.lessons = before;
            return null;
        });
    }

    /** One short page, with the full rules one button away; a running match never offers to leave for the lessons. */
    @Test void howToPlayIsShortAndTheDetailsStayAvailable() throws Exception {
        fx(() -> {
            Stage stage = new Stage();
            for (Rules rules : List.of(Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK)) {
                StartView.instructions(stage, rules, () -> new StartView(stage));
                int words = stage.getScene().getRoot().lookupAll("*").stream()
                        .filter(n -> n instanceof Labeled && !(n instanceof ButtonBase))
                        .mapToInt(n -> ((Labeled) n).getText().split("\\s+").length).sum();
                assertTrue(words < 90, rules.name() + " uses " + words + " words");
                assertTrue(shows(stage, String.valueOf(rules.winningEnergy())));
                assertFalse(shows(stage, "Learn to Play"));
                named(stage, "More details").fire();
                assertTrue(shows(stage, rules.title() + " rules"));
                assertTrue(shows(stage, "costs Scarers 100"));
                assertTrue(shows(stage, String.valueOf(rules.resetSetback())) || rules.holdsCards());
                named(stage, "Back").fire();
                assertTrue(shows(stage, "How to play"));
            }
            StartView.instructions(stage, () -> new StartView(stage));
            assertNotNull(named(stage, "Learn to Play"));
            return null;
        });
    }

    @Test void raceBoardFollowsAFullComputerMatch() throws Exception {
        Game game = new Game(Content.load(), new Game.Setup(Role.SCARER, 64, Rules.CLASSIC));
        RaceBoard board = fx(() -> new RaceBoard(game, text -> { }));
        fx(() -> {
            for (int i = 1; i < Constants.BOARD_SIZE; i++) {
                var a = Board.coordinate(i - 1);
                var b = Board.coordinate(i);
                double dx = board.tile(i).getLayoutX() - board.tile(i - 1).getLayoutX();
                double dy = board.tile(i).getLayoutY() - board.tile(i - 1).getLayoutY();
                assertEquals(Integer.signum(b.column() - a.column()), (int) Math.signum(dx), "tile " + i);
                assertEquals(-Integer.signum(b.row() - a.row()), (int) Math.signum(dy), "rows rise up the screen at " + i);
            }
            return null;
        });
        ComputerPlayer one = ComputerPlayer.create(Difficulty.MEDIUM, 3), two = ComputerPlayer.create(Difficulty.EASY, 4);
        int commands = 0;
        while (game.getWinner() == null) {
            var cpu = game.getCurrent() == game.getPlayer() ? one : two;
            assertTrue(game.submit(game.command(cpu.choose(game))).accepted());
            commands++;
            fx(() -> { board.update(game); return null; });
        }
        int nodes = fx(() -> {
            board.update(game);
            return board.lookupAll("*").size();
        });
        fx(() -> { board.update(game); return null; });
        assertEquals(nodes, (int) fx(() -> board.lookupAll("*").size()), "repeated refreshes create no nodes");
        assertTrue(commands > 20);
    }
}
