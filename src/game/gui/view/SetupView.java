package game.gui.view;

import game.ai.Difficulty;
import game.engine.Role;
import game.engine.Rules;
import game.engine.dataloader.DataLoader;
import game.gui.controller.GameController;
import game.gui.controller.MatchOptions;
import game.gui.factory.CrewPicker;
import game.gui.factory.Symbol;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.io.IOException;

import static game.gui.factory.Factory.*;

public final class SetupView {
    private Role team;
    private Rules rules;

    private static TextField name(String initial, String hint) {
        TextField field = new TextField(initial);
        field.setPromptText(hint);
        field.setAccessibleText(hint);
        field.setPrefColumnCount(10);
        field.setTextFormatter(new TextFormatter<>(edit -> {
            String value = edit.getControlNewText();
            return value.length() <= 12 && value.codePoints().noneMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT) ? edit : null;
        }));
        return field;
    }
    private final Label first = label("", "name");
    private final Label second = label("", "name");
    private CrewPicker hero;
    private CrewPicker rival;

    public SetupView(Stage stage, MatchOptions options) {
        Button back = button("Home", "small", () -> new StartView(stage));
        back.setCancelButton(true);
        try {
            var roster = DataLoader.readMonsters();
            hero = new CrewPicker(roster);
            rival = new CrewPicker(roster);
        } catch (IOException error) {
            show(stage, new StackPane(plate(540, wrapped(error.getMessage(), "name"), back)), true);
            return;
        }
        team = options.team();
        ToggleGroup modes = new ToggleGroup();
        var cpu = selector("Against computer", modes, true);
        var local = selector("Local two-player", modes, false);
        var level = new ChoiceBox<Difficulty>();
        level.getItems().setAll(Difficulty.values());
        level.setAccessibleText("Computer difficulty");
        var difficulty = row(8, label("Difficulty", "name"), level);
        difficulty.visibleProperty().bind(cpu.selectedProperty());
        difficulty.managedProperty().bind(difficulty.visibleProperty());
        level.disableProperty().bind(cpu.selectedProperty().not());
        level.valueProperty().addListener((obs, old, value) -> level.setTooltip(hint(value.description())));
        level.setValue(options.difficulty() == null ? Difficulty.MEDIUM : options.difficulty());
        ToggleGroup opening = new ToggleGroup();
        var left = selector("Player 1", opening, false);
        var right = selector("Player 2", opening, true);
        (options.rivalOpens() ? right : left).setSelected(true);
        modes.selectedToggleProperty().addListener((obs, old, next) -> {
            if (next == null) return;
            left.setText(cpu.isSelected() ? "You" : "Player 1");
            right.setText(cpu.isSelected() ? "Computer" : "Player 2");
            updateLabels(cpu.isSelected());
        });
        (options.difficulty() == null ? local : cpu).setSelected(true);
        hero.showTeam(team, options.hero());
        rival.showTeam(team.opposite(), options.rival());
        var swap = button("Swap teams", "small", () -> {
            team = team.opposite();
            hero.showTeam(team, hero.choice());
            rival.showTeam(team.opposite(), rival.choice());
            updateLabels(cpu.isSelected());
        });
        var name1 = name(options.firstName(), "Player 1 name");
        var name2 = name(options.secondName(), "Player 2 name");
        name2.visibleProperty().bind(local.selectedProperty());
        name2.managedProperty().bind(name2.visibleProperty());
        var variants = new ToggleGroup();
        var toolbar = row(12, back);
        var summary = label("", "detail");
        summary.getStyleClass().add("mode-summary");
        variants.selectedToggleProperty().addListener((obs, old, pick) -> {
            if (pick == null) return;
            rules = (Rules) pick.getUserData();
            hero.rules(rules);
            rival.rules(rules);
            String description = rules.holdsCards() ? "One public card each · Play or trade for " + rules.cardTrade() + " instead of power"
                    : rules.extraSteps() > 0 ? "About 3–5 min · +" + rules.extraSteps()
                    + " steps per roll · Second player starts with +" + rules.secondSeatEnergy() + " energy"
                    : "Move or brake · Cards resolve on landing";
            summary.setText("Cell 99 + " + rules.winningEnergy() + " energy    /    " + description);
        });
        for (Rules variant : new Rules[]{Rules.CLASSIC, Rules.STRATEGY, Rules.QUICK}) {
            var pick = selector(variant.title(), variants, variant);
            toolbar.getChildren().add(pick);
            if (variant.equals(options.rules())) pick.setSelected(true);
        }
        java.util.function.Supplier<MatchOptions> chosen = () -> new MatchOptions(team, hero.choice(), rival.choice(),
                cpu.isSelected() ? level.getValue() : null, right.isSelected(), rules, name1.getText(),
                cpu.isSelected() ? "" : name2.getText());
        VBox menu = new VBox(9);
        StackPane screen = new StackPane(menu);
        Runnable present = () -> {
            show(stage, screen, true);
            grow(menu, stage);
        };
        // Back returns to this same screen, so every choice and typed name is still there, finished or not.
        var modeHelp = button("Mode rules", "small", () -> StartView.instructions(stage, rules, present, true));
        modeHelp.setId("mode-rules");
        toolbar.getChildren().addAll(modeHelp, fullscreen(stage));
        Button start = button("Start match", "primary", () -> GameController.start(stage, chosen.get()));
        var duplicate = javafx.beans.binding.Bindings.createBooleanBinding(() ->
                MatchOptions.sameSeats(name1.getText(), name2.getText(), cpu.isSelected() ? level.getValue() : null),
                cpu.selectedProperty(), level.valueProperty(), name1.textProperty(), name2.textProperty());
        start.disableProperty().bind(duplicate);
        start.textProperty().bind(javafx.beans.binding.Bindings.when(duplicate).then("Use distinct names").otherwise("Start match"));
        start.setDefaultButton(true);
        HBox seats = row(16, seat(first, name1, hero), seat(second, name2, rival));
        HBox settings = row(16, cpu, local, difficulty, swap);
        var bottom = row(12, label("First turn", "name"), left, right, start);
        menu.getChildren().addAll(toolbar, summary, settings, seats, bottom);
        var saved = game.progress.SavedMatch.load();
        if (saved.available()) {
            var warning = label("Starting a new match replaces your saved match (" + saved.match().label()
                    + "). To keep playing it, choose Continue on Home.", "turn");
            warning.setId("replace-note");
            menu.getChildren().add(2, warning);
        }
        menu.setAlignment(Pos.CENTER);
        menu.getStyleClass().add("setup");
        menu.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        present.run();
        start.requestFocus();
    }

    private VBox seat(Label title, TextField name, CrewPicker picker) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        // The seat is always written in full; a long name scrolls inside its field instead.
        title.setMinWidth(Region.USE_PREF_SIZE);
        picker.randomSelector().setMinWidth(Region.USE_PREF_SIZE);
        name.setMinWidth(90);
        VBox side = plate(530, row(8, title, gap, name, picker.randomSelector()), picker);
        side.setPrefWidth(530);
        side.getStyleClass().add("seat");
        return side;
    }

    private void updateLabels(boolean computer) {
        teamLabel(first, computer ? "You" : "Player 1", team);
        teamLabel(second, computer ? "Computer" : "Player 2", team.opposite());
    }

    private void teamLabel(Label label, String seat, Role role) {
        label.setText(seat + "  ·  " + (role == Role.SCARER ? "Scarers" : "Laughers"));
        label.setGraphic((role == Role.SCARER ? Symbol.SCARER : Symbol.LAUGHER).draw(26));
    }
}
