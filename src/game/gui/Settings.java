package game.gui;

import game.progress.Lesson;
import game.progress.Storage;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Application-wide preferences: audio, display, animation, accessibility and lesson progress.
 * Changes take effect immediately, including during playback. The file is versioned; every value is
 * validated and falls back on its own, so one bad entry never resets the rest. A file that cannot be
 * parsed at all is kept as {@code .damaged} before defaults are saved over it, and entries written by
 * a newer version are carried forward unchanged. So are the guided-match entries of version 1.0.0.
 */
public final class Settings {
    public static final int VERSION = 2;
    /** Declared before CURRENT: static fields initialise in order, and CURRENT reads this set. */
    private static final Set<String> KNOWN = Set.of("version", "master", "music", "effects", "mute", "reduced",
            "speed", "fullscreen", "largeText", "tips", "practiceHints", "lessons", "firstMatchDone");

    public static final Settings CURRENT = new Settings(Path.of(System.getProperty("doorwayderby.settings",
            Storage.home().resolve("playback.properties").toString())));

    public enum Pace {
        SLOW(.5), NORMAL(1), FAST(2), EXPRESS(4);
        public final double rate;
        Pace(double rate) { this.rate = rate; }
        @Override public String toString() { return rate == .5 ? "0.5×" : (int) rate + "×"; }
    }

    private final Path path;
    private final java.util.concurrent.ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "save-settings");
        thread.setDaemon(true);
        return thread;
    });
    private final Properties carried = new Properties();
    private volatile boolean damaged;
    public volatile int master, music, effects;
    public volatile boolean muted, reduced;
    public volatile Pace pace;
    /** Display: open in fullscreen; larger type throughout. */
    public volatile boolean fullscreen, largeText;
    /** Contextual first-match tips and hints. */
    public volatile boolean tips;
    /** Hints in the practice match, on request and after a costly move. */
    public volatile boolean practiceHints;
    /** Mini lessons finished so far, in any order; separate from competitive statistics. */
    public volatile Set<Lesson> lessons;
    /** A full match was finished at least once, so first-match guidance can step back. */
    public volatile boolean firstMatchDone;
    private volatile String notice = "", unsaved = "";

    public Settings(Path path) {
        this.path = path.toAbsolutePath();
        Properties data = new Properties();
        if (Files.isRegularFile(path)) {
            try (Reader in = Files.newBufferedReader(path, StandardCharsets.ISO_8859_1)) {
                data.load(in);
            } catch (IOException | IllegalArgumentException | SecurityException unreadable) {
                data.clear();
                damaged = true;
                notice = "Preferences could not be read and were reset. The old file is kept as "
                        + path.getFileName() + ".damaged.";
            }
        }
        int version = level(data, "version", 1, Integer.MAX_VALUE, 1);
        if (version > VERSION) notice = "Preferences come from a newer Doorway Derby; unknown entries are kept.";
        for (String key : data.stringPropertyNames()) if (!KNOWN.contains(key)) carried.setProperty(key, data.getProperty(key));
        master = level(data, "master", 0, 100, 65);
        music = level(data, "music", 0, 100, 36);
        effects = level(data, "effects", 0, 100, 75);
        muted = flag(data, "mute", false);
        reduced = flag(data, "reduced", false);
        pace = choice(Pace.class, data.getProperty("speed"), Pace.NORMAL);
        fullscreen = flag(data, "fullscreen", false);
        largeText = flag(data, "largeText", false);
        tips = flag(data, "tips", true);
        practiceHints = flag(data, "practiceHints", true);
        lessons = lessons(data.getProperty("lessons", ""));
        firstMatchDone = flag(data, "firstMatchDone", false);
    }

    /** A sentence when the file could not be written, was damaged or is newer, else empty. */
    public String notice() { return unsaved.isEmpty() ? notice : unsaved; }

    /** Names that are not lessons are skipped, so one bad entry never costs the others. */
    private static Set<Lesson> lessons(String names) {
        var done = EnumSet.noneOf(Lesson.class);
        for (String name : names.split(",")) {
            Lesson lesson = choice(Lesson.class, name, null);
            if (lesson != null) done.add(lesson);
        }
        return Collections.unmodifiableSet(done);
    }

    public void finished(Lesson lesson) {
        var done = EnumSet.of(lesson);
        done.addAll(lessons);
        lessons = Collections.unmodifiableSet(done);
        save();
    }

    private static int level(Properties data, String key, int min, int max, int fallback) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(data.getProperty(key).strip())));
        } catch (NumberFormatException | NullPointerException invalid) {
            return fallback;
        }
    }

    private static boolean flag(Properties data, String key, boolean fallback) {
        String value = data.getProperty(key);
        if ("true".equalsIgnoreCase(value == null ? null : value.strip())) return true;
        if ("false".equalsIgnoreCase(value == null ? null : value.strip())) return false;
        return fallback;
    }

    private static <E extends Enum<E>> E choice(Class<E> type, String value, E fallback) {
        try {
            return Enum.valueOf(type, value.strip());
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return fallback;
        }
    }

    public void save() {
        var data = new Properties();
        data.putAll(carried);
        data.setProperty("version", Integer.toString(VERSION));
        data.setProperty("master", Integer.toString(master));
        data.setProperty("music", Integer.toString(music));
        data.setProperty("effects", Integer.toString(effects));
        data.setProperty("mute", Boolean.toString(muted));
        data.setProperty("reduced", Boolean.toString(reduced));
        data.setProperty("speed", pace.name());
        data.setProperty("fullscreen", Boolean.toString(fullscreen));
        data.setProperty("largeText", Boolean.toString(largeText));
        data.setProperty("tips", Boolean.toString(tips));
        data.setProperty("practiceHints", Boolean.toString(practiceHints));
        data.setProperty("lessons", lessons.stream().map(Lesson::name).collect(java.util.stream.Collectors.joining(",")));
        data.setProperty("firstMatchDone", Boolean.toString(firstMatchDone));
        writer.execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                if (damaged && Files.exists(path)) {
                    Files.move(path, path.resolveSibling(path.getFileName() + ".damaged"), StandardCopyOption.REPLACE_EXISTING);
                    damaged = false;
                }
                Path temp = path.resolveSibling(path.getFileName() + ".tmp");
                try (var out = Files.newOutputStream(temp)) {
                    data.store(out, "Doorway Derby preferences");
                }
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                unsaved = "";
            } catch (IOException | SecurityException error) {
                System.err.println("Could not save preferences: " + error);
                unsaved = "Your settings could not be saved. " + Storage.unwritable();
            }
        });
    }

    /** Waits for queued writes; tests and shutdown use it. */
    public void flush() {
        var done = new java.util.concurrent.CompletableFuture<Void>();
        writer.execute(() -> done.complete(null));
        try {
            done.get(2, TimeUnit.SECONDS);
        } catch (Exception interrupted) {
            if (interrupted instanceof InterruptedException) Thread.currentThread().interrupt();
        }
    }

    public void finish() {
        save();
        writer.shutdown();
        try {
            writer.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
