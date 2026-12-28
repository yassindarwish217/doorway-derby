package game.gui.factory;

import javafx.scene.layout.Region;

/**
 * Holds one whole screen or dialog. When the window has less room than the screen needs, the screen keeps its
 * smallest complete layout and is scaled down as one picture, so no text or button ends up outside the window.
 */
public final class FitPane extends Region {
    private final Region screen;

    public FitPane(Region screen) {
        this.screen = screen;
        getChildren().add(screen);
    }

    @Override protected void layoutChildren() {
        double width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0) return;
        double factor = Math.min(1, width / screen.minWidth(-1));
        factor = Math.min(factor, height / screen.minHeight(width / factor));
        double w = width / factor, h = height / factor;
        // Scaling keeps the centre in place, so the enlarged layout is centred on the window first.
        screen.resizeRelocate((width - w) / 2, (height - h) / 2, w, h);
        screen.setScaleX(factor);
        screen.setScaleY(factor);
    }

    /** The window decides the size, never the screen inside it. */
    @Override protected double computeMinWidth(double height) { return 0; }
    @Override protected double computeMinHeight(double width) { return 0; }
}
