package game.gui.factory;

import game.engine.Constants;
import game.engine.Player;
import game.engine.Rules;
import javafx.geometry.Pos;
import javafx.css.PseudoClass;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.*;

import static game.gui.factory.Factory.*;

/** Reusable live player summary, bound to one seat for the lifetime of the match. */
public final class PortraitPanel extends VBox {
    private final Player player;
    private final EnergyMeter meter;
    private final int target;
    private final java.util.function.IntSupplier toll;
    private final Label turn = label("", "turn");
    private final Label position = label("", "detail");
    private final Label progress = label("", "secondary");
    private final Label description;
    private final VBox effects = new VBox(4);
    private final ClassGuide guide;

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");

    /** @param toll energy the finish door would still take from this racer on arrival, or 0 */
    public PortraitPanel(Player player, Rules rules, String seat, java.util.function.IntSupplier toll) {
        super(7);
        this.player = player;
        this.toll = toll;
        target = rules.winningEnergy();
        meter = new EnergyMeter(target);
        var monster = player.getMonster();
        guide = ClassGuide.of(monster.type(), rules);
        setAlignment(Pos.CENTER);
        setMaxHeight(USE_PREF_SIZE);
        getStyleClass().addAll("plate", "player");
        Label identity = label(monster.type().displayName(), "secondary");
        Label team = label(player.getOriginalRole().toString(), "detail");
        VBox title = new VBox(2, label(player.getName(), "hero"), identity, team);
        title.setAlignment(Pos.CENTER_LEFT);
        Label power = status(guide.power() + "  ·  " + rules.powerupCost(), Symbol.ability(monster.type()));
        effects.setAlignment(Pos.CENTER);
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        var owner = label(seat, "eyebrow");
        owner.setTooltip(hint(seat));
        var head = row(6, owner, gap, turn);
        var face = portrait(monster, 82);
        face.fitWidthProperty().bind(javafx.beans.binding.Bindings.min(112, widthProperty().multiply(.34)));
        face.fitHeightProperty().bind(face.fitWidthProperty());
        description = wrapped(guide.effect(), "secondary");
        description.managedProperty().bind(description.visibleProperty());
        getChildren().addAll(head, row(10, face, title), position, meter, progress, power, description, effects);
        Tooltip.install(this, hint(guide.passive() + "\n" + guide.effect() + "\n" + guide.tip()));
    }

    public void displayEnergy(int value) {
        meter.update(value);
        int cost = toll.getAsInt();
        progress.setText(value < target ? (target - value) + " energy to go"
                : value < target + cost ? "Finish door takes " + cost + ": " + (target + cost - value) + " more" : "Ready for the finish");
    }

    public void displayPosition(int cell) {
        position.setText("Cell " + cell + " / " + Constants.WINNING_POSITION);
    }

    public void update(boolean active) {
        pseudoClassStateChanged(ACTIVE, active);
        turn.setText(active ? "ON TURN" : "WAITING");
        displayPosition(player.getPosition());
        displayEnergy(player.getEnergy());
        if (player.hasWon()) progress.setText("Winner!");
        effects.getChildren().clear();
        if (player.isShielded()) effects.getChildren().add(status("Shield active", Symbol.SHIELD));
        if (player.isFrozen()) effects.getChildren().add(status("Skip next turn", Symbol.FROST));
        if (player.isConfused()) effects.getChildren().add(status(
                "Now " + player.getRole() + " · " + player.getConfusionTurns()
                        + (player.getConfusionTurns() == 1 ? " turn" : " turns"), Symbol.SCRAMBLE));
        if (player.getSpeedTurns() > 0) {
            String moves = player.getSpeedTurns() + (player.getSpeedTurns() == 1 ? " move" : " moves");
            effects.getChildren().add(status(guide.power() + " · " + moves, Symbol.ability(player.getMonster().type())));
        }
        description.setVisible(effects.getChildren().size() < 2);
    }
}
