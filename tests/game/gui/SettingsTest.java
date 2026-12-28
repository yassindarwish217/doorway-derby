package game.gui;

import game.progress.Lesson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    @Test void aFailedWriteIsMentionedUntilOneSucceeds(@TempDir Path dir) throws Exception {
        Path blocked = Files.writeString(dir.resolve("profile"), "");
        var settings = new Settings(blocked.resolve("playback.properties"));
        settings.save();
        for (int i = 0; i < 200 && settings.notice().isEmpty(); i++) Thread.sleep(10);   // written in the background
        assertTrue(settings.notice().startsWith("Your settings could not be saved."), settings.notice());
        Files.delete(blocked);
        settings.finish();
        assertEquals("", settings.notice());
    }

    @Test void allPreferencesSurviveRelaunch(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("player/levels.properties");
        var original = new Settings(file);
        original.master = 90;
        original.music = 0;
        original.effects = 48;
        original.muted = true;
        original.reduced = true;
        original.pace = Settings.Pace.EXPRESS;
        original.fullscreen = true;
        original.largeText = true;
        original.tips = false;
        original.practiceHints = false;
        original.finished(Lesson.WINNING);
        original.finished(Lesson.DOORS);
        original.finished(Lesson.DOORS);
        original.firstMatchDone = true;
        original.finish();
        var restored = new Settings(file);
        assertEquals(90, restored.master);
        assertEquals(0, restored.music);
        assertEquals(48, restored.effects);
        assertTrue(restored.muted);
        assertTrue(restored.reduced);
        assertEquals(Settings.Pace.EXPRESS, restored.pace);
        assertTrue(restored.fullscreen);
        assertTrue(restored.largeText);
        assertFalse(restored.tips);
        assertFalse(restored.practiceHints);
        assertEquals(Set.of(Lesson.DOORS, Lesson.WINNING), restored.lessons);
        assertTrue(restored.firstMatchDone);
        assertTrue(restored.notice().isEmpty());
        assertTrue(Files.readString(file).contains("version=2"));
    }

    @Test void missingFileGivesFriendlyDefaults(@TempDir Path dir) {
        var settings = new Settings(dir.resolve("none.properties"));
        assertTrue(settings.tips);
        assertFalse(settings.fullscreen || settings.largeText || settings.reduced || settings.muted);
        assertTrue(settings.practiceHints);
        assertTrue(settings.lessons.isEmpty());
        assertTrue(settings.notice().isEmpty());
    }

    @Test void oneBadEntryNeverResetsTheOthers(@TempDir Path dir) throws Exception {
        var file = dir.resolve("mixed.properties");
        Files.writeString(file, "version=1\nmaster=20\nlessons=MOVING,LATER,,POWERS\npracticeHints=perhaps\nlargeText=maybe\nreduced=true\n");
        var settings = new Settings(file);
        assertEquals(20, settings.master);
        assertTrue(settings.reduced);
        assertEquals(Set.of(Lesson.MOVING, Lesson.POWERS), settings.lessons);
        assertTrue(settings.practiceHints);
        assertFalse(settings.largeText);
    }

    /** Preferences of version 1.0.0 keep working, and going back to that version finds its entries. */
    @Test void guidedMatchEntriesOfTheFirstReleaseAreKept(@TempDir Path dir) throws Exception {
        var file = dir.resolve("old.properties");
        Files.writeString(file, "version=2\nmaster=20\ntutorial=DONE\ntutorialLessons=9\nfirstMatchDone=true\n");
        var settings = new Settings(file);
        assertEquals(20, settings.master);
        assertTrue(settings.firstMatchDone);
        assertTrue(settings.lessons.isEmpty());
        settings.save();
        settings.flush();
        String written = Files.readString(file);
        assertTrue(written.contains("tutorial=DONE") && written.contains("tutorialLessons=9"), written);
    }

    @Test void unreadableFileIsKeptAsideBeforeDefaultsAreSaved(@TempDir Path dir) throws Exception {
        var file = dir.resolve("broken.properties");
        Files.writeString(file, "master=\\u12G4\n");
        var settings = new Settings(file);
        assertFalse(settings.notice().isEmpty());
        assertEquals(65, settings.master);
        settings.save();
        settings.flush();
        assertEquals("master=\\u12G4\n", Files.readString(dir.resolve("broken.properties.damaged")));
        assertTrue(new Settings(file).notice().isEmpty());
    }

    @Test void newerEntriesAreCarriedForward(@TempDir Path dir) throws Exception {
        var file = dir.resolve("newer.properties");
        Files.writeString(file, "version=9\ncolourTheme=dusk\nmusic=12\n");
        var settings = new Settings(file);
        assertFalse(settings.notice().isEmpty());
        assertEquals(12, settings.music);
        settings.save();
        settings.flush();
        assertTrue(Files.readString(file).contains("colourTheme=dusk"));
    }

    @Test void invalidPreferencesFallBackOrClamp(@TempDir Path dir) throws Exception {
        var file = dir.resolve("bad.properties");
        Files.writeString(file, "music=wrong\nmaster=101\neffects=-8\nspeed=invalid\n");
        var settings = new Settings(file);
        assertEquals(100, settings.master);
        assertEquals(36, settings.music);
        assertEquals(0, settings.effects);
        assertEquals(Settings.Pace.NORMAL, settings.pace);
    }
}
