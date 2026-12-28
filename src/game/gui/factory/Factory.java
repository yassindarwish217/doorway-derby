package game.gui.factory;

import game.engine.Role;
import game.gui.Settings;
import game.gui.sound.Sound;
import javafx.animation.*;
import game.engine.monsters.Monster;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyCodeCombination;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.util.Duration;

import java.util.Objects;

/** Shared foundry artwork and controls. Load only on the JavaFX application thread. */
public final class Factory {
    private Factory() {}

    private static String url(String file) {
        return Objects.requireNonNull(Factory.class.getResource("/assets/factory/" + file), file).toExternalForm();
    }

    private static final Image HALL = new Image(url("foundry.png"));
    private static final Image LOGO = new Image(url("wordmark.png"), 900, 0, true, true);
    private static final Image CREW = new Image(url("crew.png"), 1024, 512, false, true);
    private static final Image TOKENS = new Image(url("crew.png"), 256, 128, false, true);

    /** The application icon (the Dasher on a foundry tile), built by packaging/tools/MakeIcons.java. */
    public static Image appIcon() {
        return new Image(url("icon.png"));
    }

    public static ImageView logo(double width) {
        ImageView image = new ImageView(LOGO);
        image.setPreserveRatio(true);
        image.setFitWidth(width);
        image.setAccessibleText("Doorway Derby");
        return image;
    }

    /** The atlas follows the two original teams. Confusion only changes the displayed status. */
    public static ImageView portrait(Monster monster, double size) {
        Image sheet = size <= 40 ? TOKENS : CREW;
        int column = switch (monster.type()) {
            case DASHER -> 0;
            case DYNAMO -> 1;
            case MULTITASKER -> 2;
            case SCHEMER -> 3;
        };
        int row = monster.getRole() == Role.SCARER ? 0 : 1;
        double side = sheet.getHeight() / 2;
        ImageView face = new ImageView(sheet);
        face.setViewport(new Rectangle2D(column * side, row * side, side, side));
        face.setFitHeight(size);
        face.setFitWidth(size);
        face.setAccessibleText(monster.getName() + ", " + monster.type().displayName());
        face.getStyleClass().add(size <= 40 ? "token" : "portrait");
        return face;
    }

    /** Keep a single window and scene so navigation preserves size and fullscreen. */
    public static void show(Stage stage, Region content, boolean dim) {
        Region shade = new Region();
        shade.getStyleClass().add(dim ? "match-shade" : "vignette");
        shade.setMouseTransparent(true);
        Region hall = new Region();
        hall.setMouseTransparent(true);
        StackPane world = new StackPane(hall, shade);
        if (!dim) world.getChildren().add(embers());
        world.getChildren().add(new FitPane(content));
        if (Settings.CURRENT.largeText) world.getStyleClass().add("large-text");
        hall.setBackground(new Background(new BackgroundImage(HALL, BackgroundRepeat.NO_REPEAT,
                BackgroundRepeat.NO_REPEAT, BackgroundPosition.CENTER,
                new BackgroundSize(-1, -1, false, false, false, true))));
        if (stage.getScene() == null) {
            var bounds = Screen.getPrimary().getVisualBounds();
            Scene scene = new Scene(world, Math.min(1366, bounds.getWidth() - 32),
                    Math.min(840, bounds.getHeight() - 56));
            scene.getStylesheets().add(url("factory.css"));
            stage.setFullScreenExitKeyCombination(KeyCombination.NO_MATCH);
            stage.setFullScreenExitHint("Press F11 to leave fullscreen");
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F11),
                    () -> stage.setFullScreen(!stage.isFullScreen()));
            stage.setScene(scene);
        } else {
            stage.getScene().setRoot(world);
        }
        if (!Settings.CURRENT.reduced) {
            var fade = new FadeTransition(Duration.millis(175), content);
            fade.setFromValue(.72);
            fade.setToValue(1);
            attached(content, fade);
        }
    }

    private static void attached(Node node, Animation animation) {
        javafx.beans.value.ChangeListener<Scene> detached = new javafx.beans.value.ChangeListener<>() {
            @Override public void changed(javafx.beans.value.ObservableValue<? extends Scene> obs, Scene before, Scene scene) {
                if (scene != null) return;
                animation.stop();
                obs.removeListener(this);
            }
        };
        node.sceneProperty().addListener(detached);
        animation.setOnFinished(e -> node.sceneProperty().removeListener(detached));
        animation.play();
    }

    /** A slow drift confined to the outside edges of the hall. */
    private static Pane embers() {
        Pane layer = new Pane();
        layer.setMouseTransparent(true);
        var random = new java.util.SplittableRandom(741);
        for (int i = 0; i < 42; i++) {
            double x = random.nextDouble(.02, .22);
            double y = random.nextDouble(.35, .97);
            Circle spark = new Circle(random.nextDouble(.7, 2), Color.web("#ffe091", random.nextDouble(.45, 1)));
            spark.centerXProperty().bind(layer.widthProperty().multiply(i % 2 == 0 ? x : 1 - x));
            spark.centerYProperty().bind(layer.heightProperty().multiply(y));
            spark.setManaged(false);
            layer.getChildren().add(spark);
        }
        if (!Settings.CURRENT.reduced) {
            var drift = new TranslateTransition(Duration.seconds(6), layer);
            drift.setByY(-22);
            drift.setByX(6);
            drift.setAutoReverse(true);
            drift.setCycleCount(Animation.INDEFINITE);
            attached(layer, drift);
        }
        return layer;
    }

    /** The largest enlargement of a centred screen on big windows. */
    private static final double MAX_GROW = 1.25;

    /**
     * On windows larger than 1440×900, enlarges a centred screen (up to 125%, never beyond the window)
     * instead of leaving a small island in a wide hall. Call after {@link #show}; smaller windows are unchanged.
     */
    public static <T extends Region> T grow(T panel, Stage stage) {
        Region world = (Region) stage.getScene().getRoot();
        var scale = javafx.beans.binding.Bindings.createDoubleBinding(() -> {
            double w = world.getWidth(), h = world.getHeight();
            double factor = Math.min(MAX_GROW, Math.min(w / 1440, h / 900));
            if (panel.getHeight() > 0) factor = Math.min(factor, (h - 40) / panel.getHeight());
            if (panel.getWidth() > 0) factor = Math.min(factor, (w - 40) / panel.getWidth());
            return Math.max(1, factor);
        }, world.widthProperty(), world.heightProperty(), panel.widthProperty(), panel.heightProperty());
        panel.scaleXProperty().bind(scale);
        panel.scaleYProperty().bind(scale);
        return panel;
    }

    public static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    public static Label wrapped(String text, String style) {
        Label label = label(text, style);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    public static HBox row(double gap, Node... children) {
        HBox row = new HBox(gap, children);
        row.setAlignment(javafx.geometry.Pos.CENTER);
        return row;
    }

    public static VBox plate(double width, Node... children) {
        VBox box = new VBox(16, children);
        box.setAlignment(javafx.geometry.Pos.CENTER);
        box.setMaxSize(width, Region.USE_PREF_SIZE);
        box.getStyleClass().add("plate");
        return box;
    }

    public static Button fullscreen(Stage stage) {
        Button toggle = button("", "small", () -> stage.setFullScreen(!stage.isFullScreen()));
        toggle.textProperty().bind(javafx.beans.binding.Bindings.when(stage.fullScreenProperty())
                .then("Window  F11").otherwise("Fullscreen  F11"));
        return toggle;
    }

    public static Button button(String text, String style, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add(style);
        feedback(button);
        button.setOnAction(e -> action.run());
        return button;
    }

    public static RadioButton selector(String text, ToggleGroup group, Object value) {
        RadioButton button = new RadioButton(text);
        feedback(button);
        button.setToggleGroup(group);
        button.setUserData(value);
        return button;
    }

    private static void feedback(javafx.scene.control.ButtonBase button) {
        var spring = new ScaleTransition(Duration.millis(95), button);
        button.armedProperty().addListener((obs, old, armed) -> {
            spring.stop();
            if (Settings.CURRENT.reduced) {
                button.setScaleX(1);
                button.setScaleY(1);
                return;
            }
            spring.setToX(armed ? .96 : 1);
            spring.setToY(armed ? .96 : 1);
            spring.playFromStart();
        });
        button.sceneProperty().addListener((obs, old, scene) -> {
            if (scene == null) {
                spring.stop();
                button.setScaleX(1);
                button.setScaleY(1);
            }
        });
        button.addEventFilter(javafx.event.ActionEvent.ACTION, e -> Sound.PLAYER.cue(Sound.Cue.CLICK));
    }

    public static void celebrate(Node portrait) {
        if (Settings.CURRENT.reduced) return;
        var rise = new TranslateTransition(Duration.millis(240), portrait);
        rise.setByY(-11);
        rise.setCycleCount(2);
        rise.setAutoReverse(true);
        attached(portrait, rise);
    }

    public static Tooltip hint(String text) {
        Tooltip tip = new Tooltip(text);
        tip.setShowDelay(Duration.millis(240));
        tip.setShowDuration(Duration.seconds(20));
        tip.setMaxWidth(360);
        tip.setWrapText(true);
        return tip;
    }

    public static Label status(String text, Symbol icon) {
        Label label = label(text, "status");
        label.setGraphic(icon.draw(18));
        return label;
    }
}
