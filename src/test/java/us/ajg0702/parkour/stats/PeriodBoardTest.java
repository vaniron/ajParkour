package us.ajg0702.parkour.stats;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodBoardTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final UUID ANNA = new UUID(0, 1);
    private static final UUID BEN = new UUID(0, 2);
    private static final UUID CYRIL = new UUID(0, 3);

    private static long at(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, PRAGUE).toInstant().toEpochMilli();
    }

    private static BoardEntry run(UUID player, int score, int time, long when) {
        return new BoardEntry(player, player.toString(), score, time, when);
    }

    private static List<UUID> players(List<BoardEntry> entries) {
        return entries.stream().map(BoardEntry::player).toList();
    }

    @Test
    void keepsEachPlayersBestRunOfTheDay() {
        PeriodBoard board = new PeriodBoard(Period.DAILY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 12, 20, at(28, 9, 1)));
        board.record(run(ANNA, 30, 50, at(28, 9, 5)));
        board.record(run(ANNA, 8, 10, at(28, 9, 9)));
        board.record(run(BEN, 15, 25, at(28, 10, 0)));

        long now = at(28, 12, 0);
        assertEquals(List.of(ANNA, BEN), players(board.top(now)));
        assertEquals(30, board.top(now).get(0).score());
        assertEquals(30, board.best(ANNA, now).score());
        assertNull(board.best(CYRIL, now));
    }

    @Test
    void tiesGoToTheShorterRunThenTheEarlierOne() {
        PeriodBoard board = new PeriodBoard(Period.DAILY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 20, 40, at(28, 9, 0)));
        board.record(run(BEN, 20, 30, at(28, 10, 0)));
        board.record(run(CYRIL, 20, 30, at(28, 9, 30)));

        assertEquals(List.of(CYRIL, BEN, ANNA), players(board.top(at(28, 12, 0))));
    }

    @Test
    void isEmptyAfterMidnightEvenBeforeAnyoneRecordsARun() {
        PeriodBoard board = new PeriodBoard(Period.DAILY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 12, 20, at(28, 23, 59)));

        assertEquals(1, board.top(at(28, 23, 59)).size());
        assertTrue(board.top(at(29, 0, 0)).isEmpty());
        assertNull(board.best(ANNA, at(29, 0, 0)));
    }

    @Test
    void startsFreshWithTheFirstRunOfTheNextDay() {
        PeriodBoard board = new PeriodBoard(Period.DAILY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 50, 60, at(28, 22, 0)));
        board.record(run(BEN, 5, 9, at(29, 0, 10)));

        assertEquals(List.of(BEN), players(board.top(at(29, 0, 11))));
    }

    @Test
    void ignoresRunsFromBeforeTheWindow() {
        PeriodBoard board = new PeriodBoard(Period.DAILY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 50, 60, at(27, 22, 0)));

        assertTrue(board.top(at(28, 9, 0)).isEmpty());
    }

    @Test
    void weeklyBoardSurvivesMidnightButNotMonday() {
        PeriodBoard board = new PeriodBoard(Period.WEEKLY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 12, 20, at(28, 9, 1)));

        assertEquals(1, board.top(at(29, 12, 0)).size());
        assertTrue(board.top(at(30, 0, 0)).isEmpty());
    }

    @Test
    void removedPlayerDisappears() {
        PeriodBoard board = new PeriodBoard(Period.DAILY, PRAGUE, DayOfWeek.MONDAY, at(28, 9, 0));
        board.record(run(ANNA, 12, 20, at(28, 9, 1)));
        board.record(run(BEN, 10, 20, at(28, 9, 2)));
        board.remove(ANNA);

        assertEquals(List.of(BEN), players(board.top(at(28, 10, 0))));
    }
}
