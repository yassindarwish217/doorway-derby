package game.progress;

import game.engine.Content;
import game.engine.Rules;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Files in tests/fixtures were written by version 1.0.0 after a door had used up a shield at 0 energy. */
class OldSaveTest {
    @TempDir Path folder;

    private static Path fixture(String mode) {
        return Path.of(System.getProperty("basedir", "."), "tests", "fixtures", "v1-" + mode + ".save");
    }

    @ParameterizedTest
    @ValueSource(strings = {"classic", "strategy", "quick"})
    void aVersionOneMatchContinuesOnItsOwnRules(String mode) throws Exception {
        SavedMatch.Slot slot = SavedMatch.load(Files.copy(fixture(mode), folder.resolve("match.save")));
        assertTrue(slot.available(), slot.message());
        assertEquals(1, slot.match().setup().rules().revision());
        assertEquals(slot.match().actions().size(), replayed(slot.match()));

        Path again = folder.resolve("again.save");
        slot.match().save(again);
        assertEquals(slot.match(), SavedMatch.load(again).match(), "saving again keeps the old rules");
    }

    @ParameterizedTest
    @ValueSource(strings = {"classic", "strategy", "quick"})
    void todaysRulesWouldNotReplayIt(String mode) throws Exception {
        SavedMatch old = SavedMatch.load(fixture(mode)).match();
        var setup = old.setup();
        var now = new SavedMatch(old.id(), old.savedAt(), new game.engine.Game.Setup(setup.side(), setup.seed(),
                Rules.named(setup.rules().name()), setup.playerClass(), setup.opponentClass()), old.team(), old.hero(),
                old.rival(), old.difficulty(), old.rivalOpens(), old.firstName(), old.secondName(), old.computerSeed(),
                old.computerDecisions(), old.elapsedMillis(), old.actions(), old.state());
        assertThrows(IllegalStateException.class, () -> now.restore(Content.load()));
    }

    private static int replayed(SavedMatch match) throws Exception {
        var restored = match.restore(Content.load());
        assertNull(restored.game().getWinner());
        assertEquals(match.state(), restored.game().state());
        return match.actions().size();
    }
}
