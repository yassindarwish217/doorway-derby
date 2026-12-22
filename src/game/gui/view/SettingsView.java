package game.gui.view;

import game.gui.Settings.Pace;
import game.gui.sound.Sound;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.function.IntConsumer;

import static game.gui.Settings.CURRENT;
import static game.gui.factory.Factory.*;

final class SettingsView {
    private SettingsView() {}

    static void open(Stage stage, Runnable back) {
        var mute = new Button(muteText());
        mute.getStyleClass().add("secondary-action");
        mute.setOnAction(e -> {
            CURRENT.muted = !CURRENT.muted;
            mute.setText(muteText());
            if (!CURRENT.muted) Sound.PLAYER.cue(Sound.Cue.CLICK);
        });
        var speed = new ChoiceBox<Pace>();
        speed.getItems().addAll(Pace.values());
        speed.setValue(CURRENT.pace);
        speed.setAccessibleText("Animation speed");
        speed.setOnAction(e -> CURRENT.pace = speed.getValue());
        var reduced = new CheckBox("Reduced motion");
        reduced.setSelected(CURRENT.reduced);
        speed.disableProperty().bind(reduced.selectedProperty());
        reduced.setOnAction(e -> CURRENT.reduced = reduced.isSelected());
        var done = button("Back", "primary", () -> {
            CURRENT.save();
            back.run();
        });
        done.setCancelButton(true);
        var full = new CheckBox("Open in fullscreen");
        full.setSelected(CURRENT.fullscreen);
        full.setOnAction(e -> {
            CURRENT.fullscreen = full.isSelected();
            stage.setFullScreen(full.isSelected());
            CURRENT.save();
        });
        var large = new CheckBox("Larger text");
        large.setSelected(CURRENT.largeText);
        large.setOnAction(e -> {
            CURRENT.largeText = large.isSelected();
            CURRENT.save();
            open(stage, back);
        });
        var tips = new CheckBox("Hints and first-match tips");
        tips.setSelected(CURRENT.tips);
        tips.setOnAction(e -> {
            CURRENT.tips = tips.isSelected();
            CURRENT.save();
        });
        var learned = label("Learn to Play  ·  " + CURRENT.lessons.size() + " of " + game.progress.Lesson.values().length + " lessons done", "secondary");
        var reset = button("Reset learning", "small", () -> {
            CURRENT.lessons = java.util.Set.of();
            CURRENT.firstMatchDone = false;
            CURRENT.save();
            open(stage, back);
        });
        reset.setId("reset-learning");
        reset.setTooltip(hint("Clears the lesson ticks and brings back first-match tips. Statistics are not affected."));
        var practice = new CheckBox("Practice match hints");
        practice.setSelected(CURRENT.practiceHints);
        practice.setOnAction(e -> {
            CURRENT.practiceHints = practice.isSelected();
            CURRENT.save();
        });
        reduced.setTooltip(hint("Skips token, die and card animations and shows each result at once."));
        VBox panel = plate(640, label("Settings", "hero"),
                section("Audio"),
                level("Master", CURRENT.master, n -> CURRENT.master = n),
                level("Music", CURRENT.music, n -> CURRENT.music = n),
                level("Effects", CURRENT.effects, n -> CURRENT.effects = n),
                mute,
                section("Animation and accessibility"),
                row(16, label("Speed", "detail"), speed, reduced),
                row(16, large, tips),
                section("Display"),
                row(16, full, label("F11 switches at any time", "secondary")),
                section("Learning"),
                row(16, learned, reset, practice),
                wrapped("Reduced motion shows results immediately. During play, press F to skip the current animation. "
                        + "Settings are saved on this computer only.", "secondary"),
                done);
        panel.setSpacing(11);
        panel.setId("settings");
        if (Sound.PLAYER.unavailable()) panel.getChildren().add(1, label("Audio output unavailable", "turn"));
        show(stage, new StackPane(panel), true);
        grow(panel, stage);
        done.requestFocus();
    }

    private static Label section(String title) {
        Label heading = label(title, "detail");
        heading.getStyleClass().add("section");
        heading.setMaxWidth(Double.MAX_VALUE);
        return heading;
    }

    private static String muteText() {
        return CURRENT.muted ? "Unmute sound" : "Mute sound";
    }

    private static HBox level(String name, int initial, IntConsumer setter) {
        Label title = label(name, "detail");
        title.setPrefWidth(72);
        Slider slider = new Slider(0, 100, initial);
        slider.setAccessibleText(name);
        slider.setBlockIncrement(5);
        slider.setPrefWidth(250);
        Label value = label(initial + "%", "name");
        value.getStyleClass().add("figure");
        value.setPrefWidth(64);
        value.setMinWidth(Region.USE_PREF_SIZE);
        value.setAlignment(Pos.CENTER_RIGHT);
        slider.valueProperty().addListener((obs, old, n) -> {
            int percent = (int) Math.round(n.doubleValue());
            setter.accept(percent);
            value.setText(percent + "%");
            if (!slider.isValueChanging()) CURRENT.save();
        });
        slider.valueChangingProperty().addListener((obs, old, dragging) -> {
            if (!dragging) CURRENT.save();
        });
        return row(12, title, slider, value);
    }
}
