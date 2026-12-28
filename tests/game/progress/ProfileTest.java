package game.progress;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProfileTest {
    static MatchSummary match(String id, boolean won, String mode, String opponent, String monster, String type,
                              String team, int turns) {
        return new MatchSummary(id, 1_700_000_000_000L, mode, opponent, monster, type, team, "Rival", won, turns,
                90_000, 1200, 1100, 1, 2, 3, 0, 0, false, 40, false);
    }

    @Test void totalsHistoryAndFavourite(@TempDir Path dir) throws Exception {
        Profile p = Profile.load(dir.resolve("p.stats"));
        assertEquals(Storage.Status.MISSING, p.status());
        assertTrue(p.notice().isEmpty());
        p.record(match("a", true, "CLASSIC", "MEDIUM", "Cragvolt", "DYNAMO", "SCARER", 50));
        p.record(match("b", false, "QUICK", "LOCAL", "Skimfin", "DASHER", "LAUGHER", 30));
        p.record(match("c", true, "QUICK", "HARD", "Cragvolt", "DYNAMO", "SCARER", 28));
        assertEquals(3, p.played());
        assertEquals(2, p.won());
        assertEquals(67, p.percent());
        assertEquals(2, p.computerPlayed());
        assertEquals(2, p.computerWon());
        assertEquals("Cragvolt", p.favorite().orElseThrow());
        assertEquals(28, p.fastestTurns());
        assertEquals(new Profile.Tally(2, 2), p.classes().get("DYNAMO"));
        assertEquals(List.of("c", "b", "a"), p.history().stream().map(MatchSummary::id).toList());
        assertEquals(3, p.powers());
        assertEquals(6, p.cards());
        Path file = dir.resolve("p.stats");
        p.save(file);
        Profile again = Profile.load(file);
        assertEquals(Storage.Status.OK, again.status());
        assertEquals(p.played(), again.played());
        assertEquals(p.history(), again.history());
        assertEquals(p.unlocked(), again.unlocked());
        assertEquals(p.classes(), again.classes());
        assertEquals(p.fastestMillis(), again.fastestMillis());
        assertTrue(again.recorded("b"));
    }

    @Test void aMatchCountsOnceButARematchCountsAgain(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("p.stats");
        Profile p = Profile.load(file);
        var first = p.record(match("same", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40));
        assertTrue(first.counted());
        p.save(file);
        Profile reloaded = Profile.load(file);
        var again = reloaded.record(match("same", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40));
        assertFalse(again.counted());
        assertTrue(again.unlocked().isEmpty());
        assertEquals(1, reloaded.played());
        assertTrue(reloaded.record(match("rematch", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40)).counted());
        assertEquals(2, reloaded.played());
    }

    @Test void aResultThatCannotBeWrittenIsNotCounted(@TempDir Path dir) throws Exception {
        String usual = System.getProperty("doorwayderby.home");
        try {
            System.setProperty("doorwayderby.home", dir.resolve("ok").toString());
            var win = match("one", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40);
            assertTrue(Profile.add(win).counted());
            assertFalse(Profile.add(win).counted(), "the same match counts once");
            assertEquals(1, Profile.load().played());
            System.setProperty("doorwayderby.home", Files.writeString(dir.resolve("file"), "").resolve("below").toString());
            assertSame(Profile.Outcome.NOT_STORED, Profile.add(win));
        } finally {
            if (usual == null) System.clearProperty("doorwayderby.home");
            else System.setProperty("doorwayderby.home", usual);
        }
    }

    /** A power from an allied station counts as used, so it rules out Bare hands, and the text says so. */
    @Test void bareHandsAlsoRulesOutFreePowers() {
        var free = new Profile().record(new MatchSummary("5", 5, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", "Skimfin",
                true, 25, 60_000, 2600, 1200, 1, 0, 1, 0, 0, false, 10, false));
        assertFalse(free.unlocked().contains(Achievement.BARE_HANDS));
    }

    @Test void achievementsUnlockOnceForTheRightMatches() {
        Profile p = new Profile();
        var plain = p.record(new MatchSummary("1", 5, "QUICK", "HARD", "Cragvolt", "DYNAMO", "SCARER", "Skimfin",
                true, 25, 60_000, 2600, 1200, 0, 0, 11, 2, 35, true, 93, true));
        assertEquals(EnumSet.of(Achievement.FIRST_SHIFT, Achievement.OVERTIME_BOSS, Achievement.BARE_HANDS,
                Achievement.EXPRESS, Achievement.PHOTO_FINISH, Achievement.COMEBACK, Achievement.SWITCHEROO,
                Achievement.COLD_FINISH, Achievement.SHIELD_WALL, Achievement.DOOR_CRAWLER, Achievement.POWERHOUSE),
                EnumSet.copyOf(plain.unlocked()));
        var loss = p.record(new MatchSummary("2", 6, "STRATEGY", "EASY", "Rusebud", "SCHEMER", "LAUGHER", "Vesperix",
                false, 80, 1, 900, 900, 5, 5, 1, 0, 0, false, 99, false));
        assertTrue(loss.unlocked().isEmpty(), "a loss earns no win achievement");
        var cards = p.record(new MatchSummary("3", 7, "STRATEGY", "EASY", "Rusebud", "SCHEMER", "LAUGHER", "Vesperix",
                true, 80, 1, 900, 900, 4, 3, 1, 0, 0, false, 10, false));
        assertEquals(List.of(Achievement.POWER_PLAY, Achievement.CARD_SHARK, Achievement.BOTH_SIDES), cards.unlocked());
        assertEquals(5L, p.unlocked().get(Achievement.FIRST_SHIFT));
        p.record(match("4", true, "CLASSIC", "LOCAL", "Skimfin", "DASHER", "LAUGHER", 60));
        var crew = p.record(match("5", true, "CLASSIC", "LOCAL", "Tinkettle", "MULTITASKER", "LAUGHER", 60));
        assertEquals(List.of(Achievement.FULL_CREW), crew.unlocked());
    }

    @Test void damagedStatisticsStartFreshKeepTheFileAndSaySo(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("p.stats");
        Files.writeString(file, "format=profile\nversion=1\nplayed=999\nchecksum=forged\n");
        Profile p = Profile.load(file);
        assertEquals(Storage.Status.DAMAGED, p.status());
        assertEquals(0, p.played());
        assertFalse(p.notice().isEmpty());
        p.record(match("x", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40));
        p.save(file);
        try (var files = Files.list(dir)) {
            assertTrue(files.anyMatch(f -> f.getFileName().toString().startsWith("p.stats.damaged-")));
        }
        assertEquals(1, Profile.load(file).played());
    }

    @Test void recoveredStatisticsComeFromTheBackup(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("p.stats");
        Profile p = Profile.load(file);
        p.record(match("1", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40));
        p.save(file);
        p.record(match("2", true, "CLASSIC", "EASY", "Cragvolt", "DYNAMO", "SCARER", 40));
        p.save(file);
        Files.writeString(file, "");
        Profile recovered = Profile.load(file);
        assertEquals(Storage.Status.RECOVERED, recovered.status());
        assertEquals(1, recovered.played());
    }
}
