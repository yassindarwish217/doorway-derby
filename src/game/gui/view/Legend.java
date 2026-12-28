package game.gui.view;

import game.engine.Role;
import game.engine.Rules;
import game.engine.cells.DoorCell;
import game.engine.dataloader.DataLoader;
import game.gui.factory.Symbol;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import static game.gui.factory.Factory.*;

/** The visual board legend: every tile, outline and status with its shape, colour and meaning. */
public final class Legend {
    private Legend() {}

    public static final String SHORTCUTS = "R roll · P power · M move · B brake · T card · C cards · H history · "
            + "L legend · F skip animation · Esc pause · F11 fullscreen · arrows and Enter inspect cells";

    public static VBox panel(Rules rules) {
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(9);
        grid.setAlignment(Pos.CENTER);
        add(grid, 0, swatch("launch", Symbol.FLAG), "Start", "Cell 0. Follow the rail arrows to 99.");
        add(grid, 1, swatch("finish", Symbol.FINISH), "Finish", "Cell 99. Win here with " + rules.winningEnergy() + " energy. " + finishDoor());
        add(grid, 2, swatch("scarer", Symbol.SCARER), "Scarer door", "Fangs. Pays Scarers once, costs Laughers.");
        add(grid, 3, swatch("laugher", Symbol.LAUGHER), "Laugher door", "Smile. Pays Laughers once, costs Scarers.");
        add(grid, 4, swatch("spent", Symbol.SPENT), "Used door", "An X. Already opened, no effect.");
        add(grid, 5, swatch("belt", Symbol.BELT), "Belt", "Carries you forward by the number shown.");
        add(grid, 6, swatch("spill", Symbol.SPILL), "Warning sign", "Slides you back and costs " + rules.slipPenalty() + " energy.");
        add(grid, 7, swatch("draw", Symbol.CARD), "Card tile", rules.holdsCards() ? "Hold one public card or resolve it."
                : "Draw a card that resolves at once.");
        add(grid, 8, swatch("station", Symbol.FOCUS), "Monster station", "Ally: free power. Rival: lose energy above its own.");
        add(grid, 9, outline("move"), "Cyan outline", "Where Move (M) lands.");
        add(grid, 10, outline("brake"), "Gold outline", "Where Brake (B) stops, one cell early.");
        add(grid, 11, icon(Symbol.SHIELD), "Shield", "Blocks the next energy loss or theft.");
        add(grid, 12, icon(Symbol.FROST), "Frost", "Skips the next turn, then thaws.");
        add(grid, 13, icon(Symbol.SCRAMBLE), "Confusion", "Doors and stations treat you as the other team.");
        add(grid, 14, icon(Symbol.RUSH), "Boost", "Faster moves; moves left shown on the panel.");
        add(grid, 15, icon(Symbol.ENERGY), "Energy meter", "Fills toward the target; the number is always shown.");
        VBox box = new VBox(12, grid, wrapped(SHORTCUTS, "detail"));
        box.setAlignment(Pos.CENTER);
        box.setId("legend");
        return box;
    }

    /** The finish is also a door, so arriving pays one team and charges the other. */
    static String finishDoor() {
        try {
            DoorCell door = null;
            for (var cell : DataLoader.readCells()) if (cell instanceof DoorCell d) door = d;
            boolean laugher = door.getRole() == Role.LAUGHER;
            return "Its door pays " + (laugher ? "Laughers" : "Scarers") + " and costs " + (laugher ? "Scarers " : "Laughers ")
                    + door.getEnergy() + ".";
        } catch (java.io.IOException unreadable) {
            return "";
        }
    }

    private static void add(GridPane grid, int index, Node mark, String name, String text) {
        int column = index / 8 * 3;
        int row = index % 8;
        var title = label(name, "name");
        title.setMinWidth(Region.USE_PREF_SIZE);
        var copy = wrapped(text, "explanation");
        copy.setPrefWidth(196);
        GridPane.setHgrow(copy, Priority.ALWAYS);
        grid.add(mark, column, row);
        grid.add(title, column + 1, row);
        grid.add(copy, column + 2, row);
    }

    static StackPane swatch(String style, Symbol symbol) {
        StackPane tile = new StackPane(symbol.draw(24));
        tile.getStyleClass().addAll("tile", style);
        tile.setMinSize(38, 38);
        tile.setMaxSize(38, 38);
        tile.setMouseTransparent(true);
        return tile;
    }

    static StackPane outline(String kind) {
        StackPane tile = new StackPane();
        tile.getStyleClass().addAll("tile", "legend-" + kind);
        tile.setMinSize(38, 38);
        tile.setMaxSize(38, 38);
        return tile;
    }

    private static StackPane icon(Symbol symbol) {
        StackPane holder = new StackPane(symbol.draw(28));
        holder.setMinSize(38, 38);
        return holder;
    }
}
