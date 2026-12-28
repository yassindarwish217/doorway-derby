package game.progress;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Versioned local files with no backend. Each file is UTF-8 {@code key=value} text with a format
 * name, a version and a SHA-256 checksum over every other entry, so a truncated, edited or partly
 * written file is detected instead of half-read.
 *
 * <p>Writes go to a temporary sibling that is flushed to disk and then moved over the target. The
 * previous valid file becomes {@code name.bak}, which is read when the main file is damaged. Nothing
 * is ever deleted silently: a damaged file about to be replaced is kept as
 * {@code name.damaged-<time>}, and a file written by a newer version is kept as
 * {@code name.v<version>-<time>}.
 */
public final class Storage {
    private Storage() {}

    public enum Status {
        /** Read and verified. */ OK,
        /** The main file was damaged or missing; the verified backup was read instead. */ RECOVERED,
        /** No file yet. */ MISSING,
        /** Present but unreadable, truncated or edited, and no usable backup. */ DAMAGED,
        /** Written by a newer Doorway Derby; left untouched. */ NEWER
    }

    /** A read attempt. {@code data} is empty unless the status is OK or RECOVERED. */
    public record Loaded(Status status, Map<String, String> data, int version, String message) {
        public Loaded { data = Collections.unmodifiableMap(new LinkedHashMap<>(data)); }
        public boolean usable() { return status == Status.OK || status == Status.RECOVERED; }
    }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Folder name used before the game was renamed to Doorway Derby. */
    static final String LEGACY_FOLDER = ".doordash";
    private static volatile boolean migrationChecked;

    /**
     * Profile folder: {@code -Ddoorwayderby.home}, or {@code ~/.doorwayderby}. The first time the
     * default folder is used, a profile left in the old {@code ~/.doordash} folder is copied over.
     */
    public static Path home() {
        String configured = System.getProperty("doorwayderby.home");
        if (configured != null) return Path.of(configured);
        Path user = Path.of(System.getProperty("user.home"));
        Path home = user.resolve(".doorwayderby");
        if (!migrationChecked) {
            synchronized (Storage.class) {
                if (!migrationChecked) {
                    migrateLegacy(user.resolve(LEGACY_FOLDER), home);
                    migrationChecked = true;
                }
            }
        }
        return home;
    }

    /**
     * Copies every file of an earlier profile folder into a new one that does not exist yet, so a
     * renamed game keeps its saves, statistics and settings. The copy is assembled in a temporary
     * sibling and moved into place, so an interrupted copy never leaves a half-filled profile. The old
     * folder is left untouched as a backup. Returns true if a profile was copied.
     */
    static boolean migrateLegacy(Path legacy, Path home) {
        if (Files.exists(home) || !Files.isDirectory(legacy)) return false;
        Path staging = home.resolveSibling(home.getFileName() + ".migrating");
        try {
            deleteTree(staging);
            try (var paths = Files.walk(legacy)) {
                for (Path source : (Iterable<Path>) paths::iterator) {
                    Path target = staging.resolve(legacy.relativize(source).toString());
                    if (Files.isDirectory(source)) Files.createDirectories(target);
                    else if (Files.isRegularFile(source)) Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
            Files.move(staging, home, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | SecurityException | java.io.UncheckedIOException error) {
            System.err.println("Could not copy the profile from " + legacy + ": " + error.getMessage());
            try { deleteTree(staging); } catch (IOException ignored) { }
            return false;
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            List<Path> all = paths.sorted(Comparator.reverseOrder()).toList();
            for (Path path : all) Files.delete(path);
        }
    }

    /** What to tell the player when a file could not be written: the folder and what to check, never a raw error. */
    public static String unwritable() {
        return "Doorway Derby cannot write to its folder, " + home()
                + ". Check that the folder is not locked and that the disk is not full.";
    }

    public static Path backup(Path file) { return file.resolveSibling(file.getFileName() + ".bak"); }

    public static Loaded read(Path file, String format, int supported) {
        Loaded main = readOne(file, format, supported);
        if (main.usable() || main.status() == Status.NEWER) return main;
        Loaded spare = readOne(backup(file), format, supported);
        if (spare.usable()) {
            String why = main.status() == Status.MISSING ? "The file was missing" : main.message();
            return new Loaded(Status.RECOVERED, spare.data(), spare.version(), why + "; restored the previous copy.");
        }
        return main;
    }

    static Loaded readOne(Path file, String format, int supported) {
        if (!Files.exists(file)) return new Loaded(Status.MISSING, Map.of(), 0, "No file yet.");
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException | java.io.UncheckedIOException error) {
            return new Loaded(Status.DAMAGED, Map.of(), 0, "Could not read " + file.getFileName() + ".");
        }
        Map<String, String> data;
        try {
            data = parse(text);
        } catch (IOException | IllegalArgumentException error) {
            return new Loaded(Status.DAMAGED, Map.of(), 0, "The file is not readable text.");
        }
        if (!format.equals(data.get("format")))
            return new Loaded(Status.DAMAGED, Map.of(), 0, "Not a Doorway Derby " + format + " file.");
        int version;
        try {
            version = Integer.parseInt(data.getOrDefault("version", ""));
        } catch (NumberFormatException invalid) {
            return new Loaded(Status.DAMAGED, Map.of(), 0, "The file has no valid version.");
        }
        if (version > supported)
            return new Loaded(Status.NEWER, Map.of(), version, "Made by a newer version of Doorway Derby (format "
                    + version + "). It was left untouched.");
        if (version < 1) return new Loaded(Status.DAMAGED, Map.of(), version, "Unknown file version.");
        String expected = data.get("checksum");
        if (expected == null || !expected.equals(checksum(data)))
            return new Loaded(Status.DAMAGED, Map.of(), version, "The file is incomplete or was changed outside the game.");
        Map<String, String> body = new LinkedHashMap<>(data);
        body.remove("format");
        body.remove("version");
        body.remove("checksum");
        return new Loaded(Status.OK, body, version, "");
    }

    /**
     * Atomically replaces the file with the given entries. Returns the path of any earlier file that
     * was kept aside because it was damaged or newer, or null.
     */
    public static synchronized Path write(Path file, String format, int version, Map<String, String> body)
            throws IOException {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("format", format);
        data.put("version", Integer.toString(version));
        for (var entry : body.entrySet()) {
            String key = entry.getKey();
            if (key.equals("format") || key.equals("version") || key.equals("checksum") || !validKey(key))
                throw new IllegalArgumentException("Reserved or invalid key " + key);
            data.put(key, Objects.requireNonNull(entry.getValue(), key));
        }
        data.put("checksum", checksum(data));
        StringBuilder text = new StringBuilder("# Doorway Derby ").append(format)
                .append(". Edits make the checksum fail; the game then keeps this file aside.\n");
        for (var entry : data.entrySet()) text.append(entry.getKey()).append('=').append(escape(entry.getValue())).append('\n');

        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Path keptAside = null;
            if (Files.exists(target)) {
                Loaded old = readOne(target, format, version);
                if (old.status() == Status.OK) {
                    Files.move(target, backup(target), StandardCopyOption.REPLACE_EXISTING);
                } else {
                    String tag = old.status() == Status.NEWER ? ".v" + old.version() + "-" : ".damaged-";
                    keptAside = unique(target.resolveSibling(target.getFileName() + tag + STAMP.format(LocalDateTime.now())));
                    Files.move(target, keptAside);
                }
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return keptAside;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * Retires a file the game no longer needs (a finished match) together with its backup. Both are
     * renamed with a {@code .finished} suffix, never deleted, and are no longer offered for recovery,
     * so a finished match cannot come back through the backup.
     */
    public static synchronized void retire(Path file) throws IOException {
        for (Path path : List.of(file, backup(file)))
            if (Files.exists(path)) Files.move(path, path.resolveSibling(path.getFileName() + ".finished"),
                    StandardCopyOption.REPLACE_EXISTING);
    }

    private static Path unique(Path path) {
        Path candidate = path;
        for (int i = 2; Files.exists(candidate); i++) candidate = path.resolveSibling(path.getFileName() + "-" + i);
        return candidate;
    }

    private static boolean validKey(String key) {
        return !key.isEmpty() && key.chars().allMatch(c -> c > ' ' && c < 127 && c != '=' && c != ':' && c != '#' && c != '!' && c != '\\');
    }

    static String checksum(Map<String, String> data) {
        StringBuilder canonical = new StringBuilder();
        new TreeMap<>(data).forEach((key, value) -> {
            if (!key.equals("checksum")) canonical.append(key).append('=').append(value).append('\n');
        });
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (Character.isISOControl(c)) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }

    static Map<String, String> parse(String text) throws IOException {
        Map<String, String> data = new LinkedHashMap<>();
        try (BufferedReader lines = new BufferedReader(new StringReader(text))) {
            String line;
            while ((line = lines.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int split = line.indexOf('=');
                if (split <= 0) throw new IllegalArgumentException("Bad line");
                String key = line.substring(0, split);
                if (!validKey(key) || data.containsKey(key)) throw new IllegalArgumentException("Bad key");
                data.put(key, unescape(line.substring(split + 1)));
            }
        }
        return data;
    }

    private static String unescape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (++i >= value.length()) throw new IllegalArgumentException("Dangling escape");
            char next = value.charAt(i);
            switch (next) {
                case '\\' -> out.append('\\');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (i + 4 >= value.length()) throw new IllegalArgumentException("Short escape");
                    out.append((char) Integer.parseInt(value.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                default -> throw new IllegalArgumentException("Unknown escape");
            }
        }
        return out.toString();
    }
}
