package us.ajg0702.parkour.stats;

import java.util.Comparator;
import java.util.UUID;

/**
 * One line of a leaderboard: a player's best run in some scope (all-time per area, or a period).
 *
 * @param time       duration of the run in seconds
 * @param achievedAt epoch millis when the run ended
 */
public record BoardEntry(UUID player, String name, int score, int time, long achievedAt) {

    /** Higher score first; ties go to the shorter run, then to whoever got there earlier. */
    public static final Comparator<BoardEntry> ORDER = Comparator
            .comparingInt(BoardEntry::score).reversed()
            .thenComparingInt(BoardEntry::time)
            .thenComparingLong(BoardEntry::achievedAt)
            .thenComparing(BoardEntry::player);

    public boolean beats(BoardEntry other) {
        return other == null || ORDER.compare(this, other) < 0;
    }

    public BoardEntry withName(String newName) {
        return new BoardEntry(player, newName, score, time, achievedAt);
    }
}
