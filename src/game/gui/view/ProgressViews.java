package game.gui.view;

import game.engine.dataloader.DataLoader;
import game.engine.monsters.Monster;
import game.engine.monsters.MonsterClass;
import game.gui.controller.GameController;
import game.gui.controller.MatchOptions;
import game.gui.factory.Symbol;
import game.progress.Achievement;
import game.progress.MatchSummary;
import game.progress.Profile;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static game.gui.factory.Factory.*;

/** Statistics and achievements. */
public final class ProgressViews {
    private ProgressViews() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.UK);

    /** Play time as shown on every screen: whole seconds that have passed, like a clock. */
    static String time(long millis) {
        long seconds = millis / 1000;
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }

    public static void statistics(Stage stage, Runnable back) {
        Profile profile = Profile.load();
        Button done = button("Back", "primary", back);
        done.setCancelButton(true);
        VBox body = new VBox(16);
        body.setAlignment(Pos.TOP_CENTER);
        if (!profile.notice().isEmpty()) body.getChildren().add(wrapped(profile.notice(), "turn"));
        if (profile.played() == 0) {
            body.getChildren().add(wrapped("No finished matches yet. Statistics, history and achievements start with your "
                    + "first completed match. Lessons and the practice match are not counted.", "explanation"));
        } else {
            body.getChildren().add(tiles(profile));
            body.getChildren().add(classes(profile));
            body.getChildren().add(history(profile.history()));
        }
        body.getChildren().add(wrapped("Counted from the first seat: you against the computer, Player 1 in local play. "
                + "Each match counts once, even after reloading.", "secondary"));
        show(stage, new StackPane(scrolling(plate(960, label("Statistics", "hero"), body, done))), true);
        done.requestFocus();
    }

    private static Node scrolling(VBox content) {
        ScrollPane scroll = new ScrollPane(new StackPane(content));
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("clear");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        StackPane.setAlignment(content, Pos.CENTER);
        ((StackPane) scroll.getContent()).setPadding(new javafx.geometry.Insets(18));
        ((StackPane) scroll.getContent()).minHeightProperty().bind(scroll.heightProperty().subtract(4));
        return scroll;
    }

    private static Node tiles(Profile p) {
        FlowPane tiles = new FlowPane(12, 12);
        tiles.setAlignment(Pos.CENTER);
        tiles.getChildren().addAll(
                tile("Games played", Integer.toString(p.played()), Symbol.FLAG),
                tile("Games won", Integer.toString(p.won()), Symbol.FINISH),
                figure(tile("Win rate", p.percent() + "%", Symbol.ENERGY)),
                tile("Against computer", p.computerWon() + " / " + p.computerPlayed(), Symbol.SCARER),
                tile("Fastest victory", p.fastestTurns() == 0 ? "None yet"
                        : p.fastestTurns() + " turns · " + time(p.fastestMillis()), Symbol.RUSH),
                tile("Highest energy", Integer.toString(p.peakEnergy()), Symbol.ENERGY),
                tile("Powers used", Integer.toString(p.powers()), Symbol.FOCUS),
                tile("Cards used", Integer.toString(p.cards()), Symbol.CARD),
                tile("Doors opened", Integer.toString(p.doors()), Symbol.LAUGHER));
        HBox top = row(18, favorite(p), tiles);
        HBox.setHgrow(tiles, Priority.ALWAYS);
        return top;
    }

    private static Node favorite(Profile p) {
        String name = p.favorite().orElse("");
        VBox box = new VBox(6, label("Favourite monster", "detail"));
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("stat");
        box.setMinWidth(150);
        try {
            for (Monster monster : DataLoader.readMonsters())
                if (monster.getName().equals(name)) box.getChildren().add(portrait(monster, 96));
        } catch (IOException ignored) {
            // The name alone still identifies the favourite.
        }
        var tally = p.monsters().get(name);
        box.getChildren().addAll(label(name, "name"), label(tally == null ? "" : tally.played() + " played · "
                + tally.won() + " won", "secondary"));
        return box;
    }

    private static VBox figure(VBox tile) {
        tile.getChildren().get(1).getStyleClass().add("figure");
        return tile;
    }

    private static VBox tile(String title, String value, Symbol icon) {
        Label number = label(value, "heading");
        number.setGraphic(icon.draw(22));
        number.setPadding(new javafx.geometry.Insets(0, 4, 0, 0));
        number.setMinWidth(Region.USE_PREF_SIZE);
        VBox tile = new VBox(4, label(title, "secondary"), number);
        tile.setAlignment(Pos.CENTER_LEFT);
        tile.getStyleClass().add("stat");
        tile.setPrefWidth(206);
        return tile;
    }

    private static Node classes(Profile p) {
        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(8);
        grid.setAlignment(Pos.CENTER);
        grid.addRow(0, label("Class performance", "detail"), label("Played", "secondary"), label("Won", "secondary"),
                label("Win rate", "secondary"));
        int row = 1;
        for (MonsterClass type : MonsterClass.values()) {
            var tally = p.classes().getOrDefault(type.name(), new Profile.Tally(0, 0));
            ProgressBar bar = new ProgressBar(tally.played() == 0 ? 0 : tally.won() / (double) tally.played());
            bar.setPrefWidth(200);
            bar.setAccessibleText(type.displayName() + " win rate " + tally.percent() + " percent");
            Label name = label(type.displayName(), "name");
            name.setGraphic(Symbol.ability(type).draw(20));
            grid.addRow(row++, name, label(Integer.toString(tally.played()), "name"),
                    label(Integer.toString(tally.won()), "name"), row(10, bar, tally.played() == 0 ? notPlayed() : percent(tally.percent())));
        }
        grid.getStyleClass().add("scoreboard");
        return grid;
    }

    /** A class never played has no win rate, rather than a misleading 0%. */
    private static Label notPlayed() {
        Label label = label("–", "secondary");
        label.setMinWidth(48);
        label.setAccessibleText("not played yet");
        return label;
    }

    private static Label percent(int value) {
        Label label = label(value + "%", "name");
        label.getStyleClass().add("figure");
        label.setMinWidth(48);
        label.setPadding(new javafx.geometry.Insets(0, 4, 0, 0));
        return label;
    }

    private static Node history(List<MatchSummary> matches) {
        VBox list = new VBox(6, label("Recent matches", "detail"));
        list.setAlignment(Pos.CENTER_LEFT);
        list.getStyleClass().add("scoreboard");
        for (MatchSummary m : matches.subList(0, Math.min(8, matches.size()))) {
            Label result = label(m.won() ? "Won" : "Lost", m.won() ? "detail" : "turn");
            result.setGraphic((m.won() ? Symbol.FINISH : Symbol.SPENT).draw(16));
            result.setMinWidth(70);
            var when = label(WHEN.format(Instant.ofEpochMilli(m.finishedAt()).atZone(ZoneId.systemDefault())), "secondary");
            when.setMinWidth(104);
            var line = row(14, result, when, label(m.modeTitle(), "name"),
                    label(m.monster() + " vs " + m.rivalMonster(), "explanation"),
                    label(m.opponentTitle(), "secondary"),
                    label(m.turns() + " turns · " + time(m.millis()), "secondary"));
            line.setAlignment(Pos.CENTER_LEFT);
            list.getChildren().add(line);
        }
        return list;
    }

    public static void achievements(Stage stage, Runnable back) {
        Profile profile = Profile.load();
        Button done = button("Back", "primary", back);
        done.setCancelButton(true);
        Map<Achievement, Long> unlocked = profile.unlocked();
        TilePane grid = new TilePane(12, 12);
        grid.setPrefColumns(4);
        grid.setAlignment(Pos.CENTER);
        grid.setTileAlignment(Pos.TOP_LEFT);
        for (Achievement goal : Achievement.values()) grid.getChildren().add(badge(goal, unlocked.get(goal)));
        var count = label(unlocked.size() + " of " + Achievement.values().length + " unlocked  ·  earned in finished "
                + "matches; lessons and the practice match do not count", "detail");
        var plate = plate(1000, label("Achievements", "hero"), count, grid, done);
        plate.setSpacing(10);
        plate.getStyleClass().add("compact-plate");
        if (!profile.notice().isEmpty()) plate.getChildren().add(1, wrapped(profile.notice(), "turn"));
        show(stage, new StackPane(scrolling(plate)), true);
        done.requestFocus();
    }

    static VBox badge(Achievement goal, Long when) {
        Node icon = Symbol.valueOf(goal.symbol()).draw(34);
        if (when == null) icon.setOpacity(.35);
        Label title = label(goal.title(), "name");
        title.setGraphic(icon);
        title.setGraphicTextGap(10);
        VBox badge = new VBox(3, title, wrapped(goal.description(), "explanation"),
                label(when == null ? "Locked" : "Unlocked " + DAY.format(Instant.ofEpochMilli(when).atZone(ZoneId.systemDefault())),
                        when == null ? "secondary" : "detail"));
        badge.getStyleClass().addAll("stat", when == null ? "locked" : "earned");
        badge.setPrefWidth(226);
        badge.setAccessibleText(goal.title() + ", " + (when == null ? "locked" : "unlocked") + ". " + goal.description());
        return badge;
    }
}
