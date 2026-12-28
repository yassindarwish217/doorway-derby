package game.gui;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Labeled;
import javafx.stage.Stage;

import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** One JavaFX toolkit for all tests that build real screens. No window is ever shown. */
public final class Fx {
    private Fx() {}

    private static Boolean toolkit;

    private static synchronized boolean started() throws Exception {
        if (toolkit != null) return toolkit;
        boolean linux = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
        boolean display = !linux || System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null;
        if (!display || "false".equals(System.getProperty("doorwayderby.fxSmoke"))) return toolkit = false;
        // On macOS the tests stay out of the Dock and never take the keyboard from the program in use.
        System.setProperty("glass.taskbarApplication", "false");
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
        } catch (IllegalStateException alreadyRunning) {
            ready.countDown();
        } catch (RuntimeException | UnsatisfiedLinkError unavailable) {
            return toolkit = false;
        }
        Platform.setImplicitExit(false);
        return toolkit = ready.await(20, TimeUnit.SECONDS);
    }

    /** Runs on the JavaFX thread and waits; the test is skipped on a machine without a display. */
    public static <T> T run(Callable<T> action) throws Exception {
        assumeTrue(started(), "no JavaFX display available");
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(60, TimeUnit.SECONDS);
    }

    /** Every node of the current screen, including the content of scroll panes. */
    public static Stream<Node> nodes(Stage stage) {
        stage.getScene().getRoot().applyCss();
        return stage.getScene().getRoot().lookupAll("*").stream();
    }

    public static boolean visible(Node node) {
        for (Node n = node; n != null; n = n.getParent()) if (!n.isVisible()) return false;
        return true;
    }

    public static boolean shows(Stage stage, String text) {
        return nodes(stage).anyMatch(n -> n instanceof Labeled l && l.getText() != null && l.getText().contains(text) && visible(n));
    }

    public static ButtonBase button(Stage stage, String text) {
        return nodes(stage).filter(n -> n instanceof ButtonBase b && text.equals(b.getText()))
                .map(ButtonBase.class::cast).findFirst().orElseThrow(() -> new AssertionError("no button " + text));
    }
}
