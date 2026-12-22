package game.gui.view;

import game.gui.Settings;
import game.gui.controller.GameController;
import game.gui.factory.Symbol;
import game.progress.Lesson;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.Set;

import static game.gui.factory.Factory.*;

/** Learn to Play: six mini lessons in any order, then an optional practice match. */
public final class LearnView {
    private LearnView() {}

    public static void open(Stage stage) {
        Set<Lesson> done = Settings.CURRENT.lessons;
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(14);
        grid.setAlignment(Pos.CENTER);
        Lesson next = null;
        Button focus = null;
        for (Lesson lesson : Lesson.values()) {
            boolean finished = done.contains(lesson);
            Button card = card(stage, lesson, finished);
            if (!finished && next == null) {
                next = lesson;
                focus = card;
                card.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("playable"), true);
            }
            grid.add(card, lesson.ordinal() % 3, lesson.ordinal() / 3);
        }
        Button practice = button("Practice match against Easy", next == null ? "primary" : "secondary-action",
                () -> GameController.practice(stage));
        practice.setId("practice");
        Button home = button("Home", "secondary-action", () -> new StartView(stage));
        home.setCancelButton(true);
        VBox plate = plate(860, label("Learn to Play", "hero"),
                label(next == null ? "All six lessons done. Ready for a match?"
                        : "Six lessons, under a minute each. Play them in any order.", "secondary"),
                grid, row(12, practice, home));
        plate.setId("learn");
        show(stage, new StackPane(plate), true);
        grow(plate, stage);
        (focus == null ? practice : focus).requestFocus();
    }

    private static Button card(Stage stage, Lesson lesson, boolean finished) {
        VBox face = new VBox(6, art(lesson).draw(44), label((lesson.ordinal() + 1) + "  " + lesson.title(), "name"),
                label(lesson.summary(), "secondary"), label(finished ? "✓ Done, play again" : "Start", finished ? "detail" : "turn"));
        face.setAlignment(Pos.CENTER);
        Button card = button("", "lesson-card", () -> GameController.lesson(stage, lesson, 0));
        card.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        card.setGraphic(face);
        card.setId("lesson-" + lesson.name());
        card.setAccessibleText("Lesson " + (lesson.ordinal() + 1) + ", " + lesson.title() + (finished ? ", done" : ""));
        return card;
    }

    static Symbol art(Lesson lesson) {
        return switch (lesson) {
            case MOVING -> Symbol.BELT;
            case DOORS -> Symbol.SCARER;
            case SPECIAL_CELLS -> Symbol.FOCUS;
            case CARDS -> Symbol.CARD;
            case POWERS -> Symbol.FROST;
            case WINNING -> Symbol.FINISH;
        };
    }
}
