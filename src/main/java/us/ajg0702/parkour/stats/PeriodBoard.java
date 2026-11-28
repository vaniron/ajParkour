package us.ajg0702.parkour.stats;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Best run per player inside the current day / week / month.
 *
 * Writers are synchronized; readers take an immutable snapshot, so placeholders can be
 * evaluated from any thread. A reader that arrives after the window has ended sees an
 * empty board even if nobody has played yet in the new window.
 */
public final class PeriodBoard {

    private record Window(long start, long end, Map<UUID, BoardEntry> best, List<BoardEntry> sorted) {
        boolean contains(long at) {
            return at >= start && at < end;
        }
    }

    private final Period period;
    private final ZoneId zone;
    private final DayOfWeek weekStart;
    private volatile Window window;

    public PeriodBoard(Period period, ZoneId zone, DayOfWeek weekStart, long now) {
        this.period = period;
        this.zone = zone;
        this.weekStart = weekStart;
        this.window = emptyWindow(now);
    }

    public Period period() {
        return period;
    }

    /** Start of the window containing {@code at}; used to decide which stored runs to load. */
    public long windowStart(long at) {
        return period.windowStart(at, zone, weekStart);
    }

    private Window emptyWindow(long at) {
        long start = windowStart(at);
        return new Window(start, period.windowEnd(start, zone), Map.of(), List.of());
    }

    /** Offers a finished run. Runs older than the current window are ignored. */
    public synchronized void record(BoardEntry run) {
        Window w = window;
        long at = run.achievedAt();
        if (at >= w.end) {
            w = emptyWindow(at);
            window = w;
        }
        if (at < w.start) return;
        if (!run.beats(w.best.get(run.player()))) return;

        Map<UUID, BoardEntry> best = new HashMap<>(w.best);
        best.put(run.player(), run);
        window = withBest(w, best);
    }

    public synchronized void remove(UUID player) {
        Window w = window;
        if (!w.best.containsKey(player)) return;
        Map<UUID, BoardEntry> best = new HashMap<>(w.best);
        best.remove(player);
        window = withBest(w, best);
    }

    public synchronized void rename(UUID player, String name) {
        Window w = window;
        BoardEntry entry = w.best.get(player);
        if (entry == null) return;
        Map<UUID, BoardEntry> best = new HashMap<>(w.best);
        best.put(player, entry.withName(name));
        window = withBest(w, best);
    }

    private static Window withBest(Window w, Map<UUID, BoardEntry> best) {
        List<BoardEntry> sorted = new ArrayList<>(best.values());
        sorted.sort(BoardEntry.ORDER);
        return new Window(w.start, w.end, Map.copyOf(best), List.copyOf(sorted));
    }

    /** Sorted entries of the window containing {@code now}; empty once the window has rolled over. */
    public List<BoardEntry> top(long now) {
        Window w = window;
        return w.contains(now) ? w.sorted : List.of();
    }

    public BoardEntry best(UUID player, long now) {
        Window w = window;
        return w.contains(now) ? w.best.get(player) : null;
    }
}
