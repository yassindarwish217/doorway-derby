package game.gui.controller;

import game.engine.*;
import game.engine.monsters.*;
import game.gui.Main;
import game.gui.factory.*;
import game.gui.view.GameView;
import javafx.application.*;
import javafx.geometry.Pos;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Comparator;

public final class FactoryCheck extends Application {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    private Stage stage;
    private File output;

    private void capture(String name, int scale) throws Exception {
        Parent root = stage.getScene().getRoot();
        root.applyCss();
        root.layout();
        var params = new SnapshotParameters();
        params.setTransform(new Scale(scale, scale));
        var image = scale == 1 ? stage.getScene().snapshot(null) : root.snapshot(params, null);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        BufferedImage png = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) png.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        ImageIO.write(png, "png", new File(output, name + ".png"));
        System.out.println(name + " " + w + "x" + h);
    }

    private Button button(String text) {
        return stage.getScene().getRoot().lookupAll(".button").stream()
                .filter(n -> n instanceof Button b && b.getText().contains(text))
                .map(Button.class::cast).findFirst().orElseThrow();
    }

    private void radio(String text) {
        stage.getScene().getRoot().lookupAll(".radio-button").stream()
                .filter(n -> n instanceof RadioButton r && text.equals(r.getText()))
                .map(RadioButton.class::cast).findFirst().orElseThrow().fire();
    }

    private void sheet(Content content, boolean reverse) throws Exception {
        VBox sheet = new VBox(16);
        sheet.setAlignment(Pos.CENTER);
        for (Role team : Role.values()) {
            HBox row = new HBox(20);
            row.setAlignment(Pos.CENTER);
            content.roster().stream().filter(m -> m.getRole() == team).sorted(Comparator.comparing(Monster::type))
                    .forEach(m -> {
                        HBox sizes = new HBox(10);
                        sizes.setAlignment(Pos.CENTER);
                        for (int px : new int[]{21, 26, 28, 36}) {
                            ImageView token = Factory.portrait(m, px);
                            if (token.getImage().isError()) throw new AssertionError("atlas");
                            sizes.getChildren().add(token);
                        }
                        Label name = Factory.label(m.getName(), "name");
                        name.setStyle("-fx-background-color: #131936; -fx-padding: 4 10;");
                        VBox col = new VBox(8, Factory.portrait(m, 88), name, sizes);
                        col.setAlignment(Pos.CENTER);
                        row.getChildren().add(col);
                    });
            row.setStyle("-fx-padding: 16; -fx-background-color: " + ((team == Role.SCARER) != reverse ? "#161938" : "#f2c387"));
            sheet.getChildren().add(row);
        }
        HBox symbols = new HBox(10);
        symbols.setAlignment(Pos.CENTER);
        for (Symbol s : Symbol.values()) symbols.getChildren().add(s.draw(25));
        for (int die = 1; die <= 6; die++) symbols.getChildren().add(Symbol.die(die, 25));
        sheet.getChildren().add(symbols);
        stage.setScene(Factory.scene(sheet, 860, 540, true));
        capture(reverse ? "details-2x" : "details", reverse ? 2 : 1);
    }

    private void run() throws Exception {
        System.out.println("Output scale " + stage.getOutputScaleX());
        Content data = Content.load();
        capture("menu", 1);
        button("How to play").fire();
        button("Back").fire();
        for (Role team : Role.values()) {
            radio(team == Role.SCARER ? "Scarers" : "Laughers");
            for (MonsterClass type : MonsterClass.values()) {
                RadioButton pick = (RadioButton) stage.getScene().lookup("#" + type.name());
                pick.fire();
                pick.requestFocus();
                if (!pick.isSelected()) throw new AssertionError(type);
                if (type == MonsterClass.MULTITASKER) capture(team.name().toLowerCase(), 1);
            }
        }
        radio("Local two-player");
        button("START").fire();
        capture("shared", 1);
        if (stage.getScene().getRoot().lookupAll(".hero").stream()
                .noneMatch(n -> ((Label) n).getText().equals("Rusebud"))) throw new AssertionError("pick");
        Game game = new Game(data, new Game.Setup(Role.SCARER, 64, Rules.CLASSIC,
                MonsterClass.DASHER, MonsterClass.MULTITASKER));
        GameController controller = new GameController(stage, game, null);
        for (int[] screen : new int[][]{{1280,720}, {1366,768}, {1440,900}, {1920,1080}}) {
            GameView view = new GameView(controller, game, screen[1] - 60);
            view.show(stage);
            view.updateAll("Both players start at the launch platform.");
            view.setButtonStates(game.can(Game.Action.POWER), true, false);
            Scene scene = stage.getScene();
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            if (scene.getWidth() > screen[0] || scene.getHeight() > screen[1] - 60)
                throw new AssertionError("Window exceeds desktop");
            if (scene.getRoot().lookupAll(".tile").size() != 100) throw new AssertionError("tile count");
            for (Node node : scene.getRoot().lookupAll(".button")) {
                var bounds = node.localToScene(node.getBoundsInLocal());
                if (bounds.getMaxY() > scene.getHeight() || bounds.getMaxX() > scene.getWidth())
                    throw new AssertionError("Button clipped " + node);
            }
            System.out.println(screen[0] + "x" + screen[1] + " fits " + scene.getWidth() + "x" + scene.getHeight());
            if (screen[1] == 720) capture("laptop", 1);

        }
        controller = new GameController(stage, game, null);
        boolean choice = false;
        boolean power = false;
        while (game.getWinner() == null && game.getTurnNumber() <= 400) {
            Game.Action action = ComputerPolicy.choose(game);
            Button control = button(switch (action) {
                case ROLL -> "[R]";
                case POWER -> "[P]";
                case MOVE -> "[M]";
                case BRAKE -> "[B]";
            });
            if (control.isDisabled()) throw new AssertionError(action);
            control.fire();
            if (game.getTurnNumber() % 5 == 0 && game.getWinner() == null) {
                Parent root = stage.getScene().getRoot();
                root.applyCss();
                root.layout();
                for (Node node : root.lookupAll(".button")) {
                    Button b = (Button) node;
                    if (b.getWidth() + 1 < b.prefWidth(-1)) throw new AssertionError("clipped " + b);
                }
            }
            if (!choice && game.getChoice() != null && game.getTurnNumber() >= 10) {
                capture("choice", 1);
                choice = true;
            }
            if (!power && action == Game.Action.POWER) {
                capture("power", 1);
                power = true;
            }
        }
        if (game.getWinner() == null || !choice) throw new AssertionError("local game");
        System.out.println("Local winner " + game.getWinner().getName() + " turn " + game.getTurnNumber());
        capture("winner", 1);
        button("Play Again").fire();
        controller.returnToMenu();
        sheet(data, false);
        sheet(data, true);
        System.out.println("PASS");
    }

    @Override public void start(Stage window) {
        stage = window;
        output = new File(getParameters().getRaw().get(0));
        output.mkdirs();
        new Main().start(stage);
        Platform.runLater(() -> {
            try {
                run();
                Platform.exit();
            } catch (Throwable failure) {
                failure.printStackTrace();
                System.exit(1);
            }
        });
    }
}
