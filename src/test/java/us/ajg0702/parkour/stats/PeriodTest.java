package us.ajg0702.parkour.stats;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PeriodTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");

    private static long at(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, PRAGUE).toInstant().toEpochMilli();
    }

    @Test
    void dayRunsFromMidnightToMidnight() {
        // Saturday 28 Nov 2026, shortly before the lobby's morning restart
        long now = at(2026, 11, 28, 3, 52);
        long start = Period.DAILY.windowStart(now, PRAGUE, DayOfWeek.MONDAY);
        assertEquals(at(2026, 11, 28, 0, 0), start);
        assertEquals(at(2026, 11, 29, 0, 0), Period.DAILY.windowEnd(start, PRAGUE));
    }

    @Test
    void weekStartsOnTheConfiguredDay() {
        long saturday = at(2026, 11, 28, 15, 0);
        long start = Period.WEEKLY.windowStart(saturday, PRAGUE, DayOfWeek.MONDAY);
        assertEquals(at(2026, 11, 23, 0, 0), start);
        assertEquals(at(2026, 11, 30, 0, 0), Period.WEEKLY.windowEnd(start, PRAGUE));

        assertEquals(at(2026, 11, 22, 0, 0), Period.WEEKLY.windowStart(saturday, PRAGUE, DayOfWeek.SUNDAY));
    }

    @Test
    void firstMomentOfTheResetDayBelongsToTheNewWeek() {
        long mondayMidnight = at(2026, 11, 30, 0, 0);
        assertEquals(mondayMidnight, Period.WEEKLY.windowStart(mondayMidnight, PRAGUE, DayOfWeek.MONDAY));
        assertEquals(at(2026, 11, 23, 0, 0), Period.WEEKLY.windowStart(mondayMidnight - 1, PRAGUE, DayOfWeek.MONDAY));
    }

    @Test
    void monthRunsFromTheFirst() {
        long start = Period.MONTHLY.windowStart(at(2026, 11, 28, 15, 0), PRAGUE, DayOfWeek.MONDAY);
        assertEquals(at(2026, 11, 1, 0, 0), start);
        assertEquals(at(2026, 12, 1, 0, 0), Period.MONTHLY.windowEnd(start, PRAGUE));
    }

    @Test
    void daysWithAClockChangeStillEndAtMidnight() {
        // 25 Oct 2026: clocks go back, the day lasts 25 hours
        long start = Period.DAILY.windowStart(at(2026, 10, 25, 12, 0), PRAGUE, DayOfWeek.MONDAY);
        long end = Period.DAILY.windowEnd(start, PRAGUE);
        assertEquals(at(2026, 10, 26, 0, 0), end);
        assertEquals(25 * 3600_000L, end - start);
    }
}
