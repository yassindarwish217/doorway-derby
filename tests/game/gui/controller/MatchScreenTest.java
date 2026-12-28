package game.gui.controller;

import game.engine.*;
import game.engine.Game.Action;
import game.engine.Game.Spot;
import game.engine.monsters.MonsterClass;
import game.gui.Fx;
import game.gui.Settings;
import game.gui.view.*;
import game.progress.*;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static game.gui.Fx.*;
import static org.junit.jupiter.api.Assertions.*;

/** The real screens around a match, built without showing a window, each test on its own profile folder. */
class MatchScreenTest {
    @TempDir Path home;
    private final String usual = System.getProperty("doorwayderby.home");

    @BeforeEach void ownProfile() { System.setProperty("doorwayderby.home", home.toString()); }

    @AfterEach void usualProfile() throws Exception {
        GameController.flushSaves();
        Settings.CURRENT.reduced = false;
        Settings.CURRENT.largeText = false;
        Settings.CURRENT.practiceHints = true;
        if (usual == null) System.clearProperty("doorwayderby.home");
        else System.setProperty("doorwayderby.home", usual);
    }

    private static Stage home() {
        Stage stage = new Stage();
        new StartView(stage);
        return stage;
    }

    private static GameController fresh(Stage stage) throws Exception {
        var options = new MatchOptions(Role.SCARER, MonsterClass.DYNAMO, MonsterClass.DASHER, null, false);
        return new GameController(stage, new Game(Content.load(), options.setup(64)), options, 1);
    }

    /** Player 1 stands on 98 with enough energy, so any roll wins. */
    private static GameController almostWon(Stage stage) throws Exception {
        var options = new MatchOptions(Role.LAUGHER, MonsterClass.DYNAMO, MonsterClass.DASHER, null, false);
        return new GameController(stage, Game.prepared(Content.load(), options.setup(5), new Spot(98, 1800),
                new Spot(20, 400), List.of()), options, 1);
    }

    /** Plays the winning move and stops while its animation is still running. */
    private static void win(GameController c) {
        c.save();
        Settings.CURRENT.reduced = true;
        c.apply(c.game().command(Action.ROLL));
        if (c.game().getWinner() == null) c.apply(c.game().command(Action.MOVE));
        assertNotNull(c.game().getWinner());
    }

    enum Exit {
        HOME { void leave(GameController c, Stage stage) { c.returnToMenu(); } },
        SETUP { void leave(GameController c, Stage stage) { c.changeSetup(); } },
        RESTART { void leave(GameController c, Stage stage) { c.restartGame(); } },
        CLOSED_WINDOW { void leave(GameController c, Stage stage) { stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_HIDDEN)); } };
        abstract void leave(GameController c, Stage stage);
    }

    @ParameterizedTest
    @EnumSource(Exit.class)
    void aWinCountsEvenIfYouLeaveDuringItsAnimation(Exit exit) throws Exception {
        run(() -> {
            Stage stage = home();
            var c = almostWon(stage);
            c.save();
            Settings.CURRENT.reduced = true;
            // A roll from 98 may first ask for a choice; only the winning command itself is animated.
            var trial = c.game().snapshot().restore();
            trial.submit(trial.command(Action.ROLL));
            Action last = trial.getWinner() != null ? Action.ROLL : Action.MOVE;
            if (last == Action.MOVE) c.apply(c.game().command(Action.ROLL));
            Settings.CURRENT.reduced = false;
            c.apply(c.game().command(last));
            assertNotNull(c.game().getWinner());
            assertTrue(c.resolving(), "the animation is still playing");
            button(stage, "Pause  Esc").fire();
            assertTrue(shows(stage, "This match is finished. It counts, even if you leave now."));
            assertFalse(shows(stage, "Practice is not saved"));
            assertEquals(0, Profile.load().played());
            exit.leave(c, stage);
            assertEquals(1, Profile.load().played());
            assertEquals(1, Profile.load().won());
            assertFalse(SavedMatch.load().available(), "a counted match cannot be continued");
            exit.leave(c, stage);
            assertEquals(1, Profile.load().played(), "and it counts once");
            return null;
        });
    }

    @ParameterizedTest
    @EnumSource(Exit.class)
    void theLastMoveIsKeptIfYouLeaveDuringItsAnimation(Exit exit) throws Exception {
        run(() -> {
            Stage stage = home();
            var c = fresh(stage);
            c.save();
            c.apply(c.game().command(Action.ROLL));
            assertTrue(c.resolving());
            assertEquals(0, SavedMatch.load().match().actions().size());
            exit.leave(c, stage);
            var saved = SavedMatch.load().match();
            assertEquals(List.of(Action.ROLL), saved.actions());
            assertEquals(c.game().state(), saved.restore(Content.load()).game().state());
            return null;
        });
    }

    @Test void restartAsksOnceThereIsAMatchToLose() throws Exception {
        run(() -> {
            Stage stage = home();
            var untouched = fresh(stage);
            button(stage, "Pause  Esc").fire();
            button(stage, "Restart match").fire();
            var c = GameController.shown;
            assertNotSame(untouched, c, "nothing was played yet, so there is nothing to ask");
            Settings.CURRENT.reduced = true;
            c.apply(c.game().command(Action.ROLL));
            for (String answer : List.of("Keep playing", "Restart")) {
                button(stage, "Pause  Esc").fire();
                button(stage, "Restart match").fire();
                assertTrue(shows(stage, "Restart this match?"));
                assertFalse(shows(stage, "Match paused"));
                assertSame(c, GameController.shown);
                button(stage, answer).fire();
                assertFalse(shows(stage, "Restart this match?"));
                assertEquals(answer.equals("Keep playing"), GameController.shown == c);
            }
            return null;
        });
    }

    @Test void modeRulesReturnToTheSameSetup() throws Exception {
        run(() -> {
            Stage stage = home();
            new SetupView(stage, MatchOptions.defaults());
            for (String choice : List.of("Quick Match", "Local two-player", "Swap teams", "Player 2")) button(stage, choice).fire();
            var names = nodes(stage).filter(TextField.class::isInstance).map(TextField.class::cast).toList();
            names.get(0).setText("Sam");
            names.get(1).setText("sam");
            assertTrue(shows(stage, "Use distinct names"));
            button(stage, "Mode rules").fire();
            assertTrue(shows(stage, "Reach cell 99 with 1100 energy to win."));
            button(stage, "Back").fire();
            assertEquals(List.of("Sam", "sam"), nodes(stage).filter(TextField.class::isInstance).map(n -> ((TextField) n).getText()).toList());
            for (String choice : List.of("Quick Match", "Local two-player", "Player 2"))
                assertTrue(((RadioButton) button(stage, choice)).isSelected(), choice);
            assertTrue(shows(stage, "Player 1  ·  Laughers"));
            return null;
        });
    }

    @Test void practiceHintsFollowTheirSettingBothWays() throws Exception {
        run(() -> {
            Stage stage = home();
            GameController.practice(stage);
            for (boolean on : new boolean[]{false, true}) {
                button(stage, "Pause  Esc").fire();
                button(stage, "Settings").fire();
                nodes(stage).filter(n -> n instanceof CheckBox b && b.getText().equals("Practice match hints"))
                        .forEach(n -> ((CheckBox) n).fire());
                button(stage, "Back").fire();
                button(stage, "Resume").fire();
                assertEquals(on, stage.getScene().getRoot().lookup("#coach") != null);
            }
            button(stage, "Turn hints off").fire();
            assertNull(stage.getScene().getRoot().lookup("#coach"));
            return null;
        });
    }

    @Test void aFolderThatCannotBeWrittenIsMentioned() throws Exception {
        Path file = Files.writeString(home.resolve("not-a-folder"), "");
        System.setProperty("doorwayderby.home", file.resolve("profile").toString());
        run(() -> {
            Stage stage = home();
            var c = fresh(stage);
            assertFalse(shows(stage, "Not saved"));
            String answer = c.save();
            assertTrue(answer.startsWith("Not saved. Doorway Derby cannot write to its folder"), answer);
            assertFalse(answer.contains(".tmp"), answer);
            assertTrue(shows(stage, "Not saved"), "the match screen says so too");
            button(stage, "Pause  Esc").fire();
            assertTrue(shows(stage, "This match is not being saved."));
            var won = almostWon(stage);
            win(won);
            won.record().stopClock();
            var outcome = Profile.add(MatchSummary.of("x", 1, won.game(), won.record().events(), won.firstSeat(), null, 1));
            assertSame(Profile.Outcome.NOT_STORED, outcome);
            new GameOverView(stage, won.game(), won.record(), won, outcome);
            assertTrue(shows(stage, "This result could not be saved"));
            assertFalse(shows(stage, "unlocked"), "nothing is announced that is not kept");
            System.setProperty("doorwayderby.home", home.toString());
            assertTrue(fresh(stage).save().startsWith("Saved at turn 1."));
            assertFalse(shows(stage, "Not saved"));
            return null;
        });
    }

    @Test void oldTutorialWordsAreGone() throws Exception {
        run(() -> {
            Stage stage = home();
            ProgressViews.statistics(stage, () -> { });
            assertTrue(shows(stage, "Lessons and the practice match are not counted."));
            ProgressViews.achievements(stage, () -> { });
            assertTrue(shows(stage, "lessons and the practice match do not count"));
            return null;
        });
    }

    /** Lays the screen out like a window of this size and lists everything cut off or shortened. */
    private static List<String> problems(Stage stage, String screen, int width, int height) {
        Parent root = stage.getScene().getRoot();
        List<String> found = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            root.resize(width, height);
            root.applyCss();
            root.layout();
        }
        nodes(stage).filter(Fx::visible).forEach(n -> {
            for (Node p = n; p != null; p = p.getParent()) if (p instanceof ScrollPane) return;
            if (n instanceof Labeled l && l.getText() != null)
                for (Node child : l.getChildrenUnmodifiable())
                    if (child instanceof Text t && t.getText().contains("...") && !l.getText().contains("..."))
                        found.add(screen + ": \"" + l.getText() + "\" shows \"" + t.getText() + "\"");
            Bounds b = n.localToScene(n.getLayoutBounds());
            if (n instanceof ButtonBase && (b.getMinX() < -1 || b.getMinY() < -1 || b.getMaxX() > width + 1 || b.getMaxY() > height + 1))
                found.add(screen + ": " + ((ButtonBase) n).getText() + " is outside at " + b);
        });
        return found;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void everyScreenFitsTheSmallestAndTheUsualWindow(boolean largeText) throws Exception {
        List<String> found = run(() -> {
            Settings.CURRENT.largeText = largeText;
            Settings.CURRENT.reduced = true;
            Stage stage = home();
            List<String> all = new ArrayList<>();
            java.util.function.Consumer<String> check = screen -> {
                for (int[] size : new int[][]{{1080, 612}, {1366, 840}})
                    all.addAll(problems(stage, screen + " " + size[0] + "x" + size[1], size[0], size[1]));
            };
            check.accept("home");
            for (String screen : List.of("Settings", "Learn to Play", "How to play", "Credits", "Statistics", "Achievements")) {
                new StartView(stage);
                button(stage, screen).fire();
                check.accept(screen);
            }
            StartView.instructions(stage, Rules.STRATEGY, () -> { });
            button(stage, "More details").fire();
            check.accept("rules");
            button(stage, "Board legend").fire();
            check.accept("legend");
            for (Rules rules : List.of(Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK)) {
                new SetupView(stage, new MatchOptions(Role.SCARER, null, MonsterClass.MULTITASKER, null, true, rules, "", ""));
                check.accept("setup " + rules.name());
            }
            for (Lesson lesson : Lesson.values()) {
                GameController.lesson(stage, lesson, 0);
                check.accept("lesson " + lesson);
            }
            GameController.practice(stage);
            check.accept("practice");
            var options = new MatchOptions(Role.SCARER, MonsterClass.MULTITASKER, MonsterClass.SCHEMER, null, false, Rules.STRATEGY, "WWWWWWWWWWWW", "");
            var c = new GameController(stage, new Game(Content.load(), options.setup(9)), options, 1);
            c.apply(c.game().command(Action.ROLL));
            c.apply(c.game().command(c.game().getChoice() == null ? Action.ROLL : Action.MOVE));
            for (String dialog : List.of("", "Legend  L", "Pause  Esc", "History  H")) {
                if (!dialog.isEmpty()) button(stage, dialog).fire();
                check.accept("match " + dialog);
                if (!dialog.isEmpty()) button(stage, dialog.startsWith("Pause") ? "Resume" : "Back to match").fire();
            }
            var won = almostWon(stage);
            win(won);
            won.record().stopClock();
            new GameOverView(stage, won.game(), won.record(), won, new Profile.Outcome(true, List.of(Achievement.FIRST_SHIFT,
                    Achievement.BARE_HANDS, Achievement.PHOTO_FINISH, Achievement.COMEBACK), true, true));
            check.accept("first win");
            return all;
        });
        assertTrue(found.isEmpty(), found.size() + " problems:\n" + String.join("\n", found));
    }
}
