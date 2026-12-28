package game.gui.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProgressViewsTest {
    /** The results screen and the statistics share this text, so one match never shows two times. */
    @Test void playedTimeIsCutToWholeSeconds() {
        assertEquals("0:00", ProgressViews.time(999));
        assertEquals("1:59", ProgressViews.time(119_999));
        assertEquals("61:05", ProgressViews.time(3_665_000));
    }
}
