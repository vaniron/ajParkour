package us.ajg0702.parkour.stats;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

public enum Period {
    DAILY, WEEKLY, MONTHLY;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Period fromKey(String key) {
        for (Period p : values()) {
            if (p.key().equalsIgnoreCase(key)) return p;
        }
        return null;
    }

    /** Start (inclusive, epoch millis) of the period window that contains {@code at}. */
    public long windowStart(long at, ZoneId zone, DayOfWeek weekStart) {
        LocalDate date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate();
        LocalDate start = switch (this) {
            case DAILY -> date;
            case WEEKLY -> date.with(TemporalAdjusters.previousOrSame(weekStart));
            case MONTHLY -> date.withDayOfMonth(1);
        };
        return start.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /** End (exclusive, epoch millis) of the window that starts at {@code windowStart}. */
    public long windowEnd(long windowStart, ZoneId zone) {
        ZonedDateTime start = Instant.ofEpochMilli(windowStart).atZone(zone);
        LocalDate date = start.toLocalDate();
        LocalDate next = switch (this) {
            case DAILY -> date.plusDays(1);
            case WEEKLY -> date.plusWeeks(1);
            case MONTHLY -> date.plusMonths(1);
        };
        return next.atStartOfDay(zone).toInstant().toEpochMilli();
    }
}
