package game.gui.controller;

import game.ai.Difficulty;
import game.engine.GameEvent;
import game.engine.Role;
import game.engine.Rules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MatchTextTest {
    /** Every event reads as a sentence: no enum constant ever reaches the history. */
    @ParameterizedTest
    @EnumSource(GameEvent.Kind.class)
    void historyNeverShowsAConstant(GameEvent.Kind kind) {
        String line = MatchRecord.describe(new GameEvent(kind, "Skimfin", 1, 0, "Door"));
        assertFalse(line.contains(kind.name()), line);
        assertFalse(line.isBlank());
    }

    @Test void historyNamesWhoOpened() {
        MatchRecord record = new MatchRecord();
        assertEquals("Turn 1\n", record.history());
        record.record(List.of(new GameEvent(GameEvent.Kind.ROLL, "Skimfin", 0, 4, "Die")));
        assertTrue(record.history().startsWith("Turn 1   ·   Skimfin\n"));
    }

    @Test void twoSeatsNeverShareAName() {
        assertFalse(MatchOptions.sameSeats("", "", null));
        assertTrue(MatchOptions.sameSeats("Player 2", "", null));
        assertTrue(MatchOptions.sameSeats("", " player 1 ", null));
        assertTrue(MatchOptions.sameSeats("Sam", "sam", null));
        assertFalse(MatchOptions.sameSeats("Sam", "Lee", null));
        assertTrue(MatchOptions.sameSeats("Easy CPU", "", Difficulty.EASY));
        assertFalse(MatchOptions.sameSeats("Easy CPU", "", Difficulty.HARD));
        assertFalse(MatchOptions.sameSeats("", "You", Difficulty.HARD), "the second name is unused against the computer");
    }

    @Test void aRematchOfAnOldMatchUsesTodaysRules() {
        var old = new MatchOptions(Role.LAUGHER, null, null, Difficulty.HARD, true, Rules.saved("QUICK", 1), "Sam", "");
        assertSame(Rules.QUICK, old.current().rules());
        assertEquals(Role.LAUGHER, old.current().team());
        assertEquals("Sam", old.current().firstName());
        assertTrue(old.current().rivalOpens());
    }
}
