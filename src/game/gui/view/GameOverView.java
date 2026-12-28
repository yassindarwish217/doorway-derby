package game.gui.view;

import game.engine.Game;
import game.gui.sound.Sound;
import game.engine.Player;
import game.gui.controller.GameController;
import game.gui.controller.MatchRecord;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import game.progress.Profile;
import game.progress.Storage;
import javafx.scene.layout.FlowPane;

import static game.engine.GameEvent.Kind.*;
import static game.gui.factory.Factory.*;

public final class GameOverView {
    public GameOverView(Stage stage, Game game, MatchRecord record, GameController controller) {
        this(stage, game, record, controller, null);
    }

    public GameOverView(Stage stage, Game game, MatchRecord record, GameController controller, Profile.Outcome outcome) {
        Player winner = game.getWinner();
        String time = ProgressViews.time(record.playedMillis());
        GridPane scores = new GridPane();
        scores.setHgap(34);
        scores.setVgap(12);
        scores.setAlignment(Pos.CENTER);
        scores.getStyleClass().add("scoreboard");
        var first = controller.firstSeat();
        var second = controller.secondSeat();
        // The winner's column is marked by a finish flag and gold type, not by colour alone.
        scores.addRow(0, label("Final score", "detail"), seat(first, winner), seat(second, winner));
        var metric = new javafx.scene.layout.ColumnConstraints();
        metric.setPercentWidth(40);
        var value = new javafx.scene.layout.ColumnConstraints();
        value.setPercentWidth(30);
        value.setHalignment(javafx.geometry.HPos.CENTER);
        scores.getColumnConstraints().setAll(metric, value, value);
        scores.setMaxWidth(560);
        score(scores, "Cell / 99", first.getPosition(), second.getPosition());
        score(scores, "Energy", first.getEnergy(), second.getEnergy());
        score(scores, "Cards drawn", record.count(first, DRAW), record.count(second, DRAW));
        if (game.getRules().holdsCards()) {
            score(scores, "Cards played", record.count(first, PLAY), record.count(second, PLAY));
            score(scores, "Cards traded", record.count(first, TRADE), record.count(second, TRADE));
        }
        score(scores, "Powers used", record.count(first, POWER), record.count(second, POWER));
        score(scores, "Doors opened", record.count(first, DOOR), record.count(second, DOOR));
        score(scores, "Peak energy", peak(record, first), peak(record, second));
        Button rematch = button(controller.practice() ? "Practice again" : "Play again", "primary", controller::restartGame);
        rematch.setDefaultButton(true);
        String name = controller.seatName(winner);
        VBox heading = new VBox(6, label(name.equals("You") ? "You win!" : name + " wins!", "hero"),
                label(game.getRules().title() + "  ·  " + winner.getName(), "detail"),
                label(game.getTurnNumber() + " turns   ·   " + time + " played", "name"));
        var champion = portrait(winner.getMonster(), 112);
        var mark = logo(game.getRules().holdsCards() ? 180 : 250);
        var result = plate(outcome != null && !outcome.unlocked().isEmpty() ? 760 : 600,
                mark, row(20, champion, heading), scores);
        if (outcome != null) result.getChildren().add(rewards(outcome));
        if (controller.practice()) result.getChildren().add(label("Practice matches are not counted in your statistics.", "secondary"));
        result.getChildren().add(row(12, rematch, button(controller.practice() ? "Play a real match" : "Change setup", "secondary-action", controller::changeSetup),
                        button("Home", "secondary-action", controller::returnToMenu)));
        result.setSpacing(12);
        show(stage, new StackPane(result), false);
        grow(result, stage);
        // Short windows drop the wordmark so the results keep a margin instead of touching the edges.
        var world = (javafx.scene.layout.Region) stage.getScene().getRoot();
        mark.visibleProperty().bind(world.heightProperty().greaterThanOrEqualTo(800));
        mark.managedProperty().bind(mark.visibleProperty());
        celebrate(champion);
        var sound = Sound.PLAYER;
        sound.cue(controller.getDifficulty() != null && winner == second ? Sound.Cue.DEFEAT : Sound.Cue.VICTORY);
        rematch.requestFocus();
    }

    private static long peak(MatchRecord record, Player player) {
        long peak = player.getEnergy();
        for (var e : record.events())
            if (e.subject().equals(player.getName()) && switch (e.kind()) {
                case REWARD, RECHARGE, LOSS, PAYMENT, TRANSFER -> true;
                default -> false;
            }) peak = Math.max(peak, Math.max(e.before(), e.after()));
        return peak;
    }

    /** Unlocks and personal bests, or a note that this match was already counted or could not be stored. */
    private static VBox rewards(Profile.Outcome outcome) {
        VBox box = new VBox(8);
        box.setAlignment(Pos.CENTER);
        box.setId("rewards");
        if (outcome == Profile.Outcome.NOT_STORED) {
            box.getChildren().add(wrapped("This result could not be saved, so it is not counted. " + Storage.unwritable(), "turn"));
            return box;
        }
        if (!outcome.counted()) {
            box.getChildren().add(label("Already counted in your statistics.", "secondary"));
            return box;
        }
        String bests = (outcome.fastest() ? "New fastest victory!   " : "") + (outcome.highest() ? "New energy record!" : "");
        if (!bests.isBlank()) box.getChildren().add(label(bests.strip(), "turn"));
        if (outcome.unlocked().isEmpty()) {
            box.getChildren().add(label("Match added to your statistics.", "secondary"));
            return box;
        }
        box.getChildren().add(label("Achievement" + (outcome.unlocked().size() == 1 ? "" : "s") + " unlocked", "detail"));
        FlowPane badges = new FlowPane(10, 10);
        badges.setAlignment(Pos.CENTER);
        for (var goal : outcome.unlocked().subList(0, Math.min(3, outcome.unlocked().size()))) {
            var badge = ProgressViews.badge(goal, System.currentTimeMillis());
            badge.setPrefWidth(220);
            badges.getChildren().add(badge);
            celebrate(badge);
        }
        box.getChildren().add(badges);
        if (outcome.unlocked().size() > 3)
            box.getChildren().add(label("+" + (outcome.unlocked().size() - 3) + " more on the Achievements screen", "secondary"));
        return box;
    }

    private static javafx.scene.control.Label seat(Player player, Player winner) {
        var name = label(player.getName(), player == winner ? "turn" : "name");
        if (player == winner) {
            name.setGraphic(game.gui.factory.Symbol.FINISH.draw(18));
            name.setAccessibleText(player.getName() + ", winner");
        }
        return name;
    }

    private static void score(GridPane grid, String metric, long first, long second) {
        grid.addRow(grid.getRowCount(), label(metric, "secondary"), label(Long.toString(first), "name"),
                label(Long.toString(second), "name"));
    }
}
