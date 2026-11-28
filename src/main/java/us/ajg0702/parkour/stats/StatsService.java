package us.ajg0702.parkour.stats;

import us.ajg0702.parkour.storage.Database;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * All player statistics, held in memory and mirrored to the database.
 *
 * Everything is loaded once at startup, so reads (placeholders, leaderboards, reward checks)
 * never touch the database and are safe from any thread. Changes must come from the server
 * thread; they update memory immediately and queue the matching database write.
 */
public final class StatsService {

    /** Pseudo-area holding each player's best score across all areas. */
    public static final String OVERALL = "overall";

    /** The monthly board needs a full month of runs, so history is never kept shorter than this. */
    private static final int MIN_HISTORY_DAYS = 32;

    /** Outcome of a finished run, with the bests as they were before it. */
    public record RunResult(int previousAreaBest, int previousOverallBest) {
    }

    private static final class Profile {
        volatile String name;
        volatile String material;
        volatile int gamesPlayed;
        final Map<String, BoardEntry> highscores = new ConcurrentHashMap<>();
    }

    private final Database db;
    private final Clock clock;
    private final ZoneId zone;
    private final DayOfWeek weekStart;
    private final int historyDays;

    private final Map<UUID, Profile> profiles = new ConcurrentHashMap<>();
    private final Map<String, List<BoardEntry>> tops = new ConcurrentHashMap<>();
    private final Map<Period, PeriodBoard> boards = new EnumMap<>(Period.class);
    private final Map<UUID, Map<String, Long>> rewardCooldowns = new ConcurrentHashMap<>();

    public StatsService(Database db, Clock clock, ZoneId zone, DayOfWeek weekStart, int historyDays) {
        this.db = db;
        this.clock = clock;
        this.zone = zone;
        this.weekStart = weekStart;
        this.historyDays = historyDays;
    }

    public static String areaKey(String area) {
        return area == null ? OVERALL : area.toLowerCase(Locale.ROOT);
    }

    /** Reads everything from the database. Blocks; call once while the plugin is enabling. */
    public void load() {
        long now = clock.millis();

        if (historyDays > 0) {
            long keepFrom = now - TimeUnit.DAYS.toMillis(Math.max(historyDays, MIN_HISTORY_DAYS));
            db.execute("delete from runs where ended_at < ?", keepFrom);
        }

        profiles.clear();
        db.query("select uuid, name, material, games_played from players", rs -> {
            Profile p = new Profile();
            p.name = rs.getString(2);
            p.material = rs.getString(3);
            p.gamesPlayed = rs.getInt(4);
            profiles.put(UUID.fromString(rs.getString(1)), p);
            return null;
        });

        Set<String> areas = new HashSet<>();
        db.query("select player, area, score, time, achieved_at from highscores", rs -> {
            UUID id = UUID.fromString(rs.getString(1));
            Profile p = profiles.computeIfAbsent(id, k -> new Profile());
            String area = rs.getString(2);
            p.highscores.put(area, new BoardEntry(id, displayName(p), rs.getInt(3), rs.getInt(4), rs.getLong(5)));
            areas.add(area);
            return null;
        });
        tops.clear();
        areas.forEach(this::rebuildTop);

        boards.clear();
        long earliest = now;
        for (Period period : Period.values()) {
            PeriodBoard board = new PeriodBoard(period, zone, weekStart, now);
            boards.put(period, board);
            earliest = Math.min(earliest, board.windowStart(now));
        }
        List<BoardEntry> recent = db.query(
                "select player, score, time, ended_at from runs where ended_at >= ? order by ended_at",
                rs -> {
                    UUID id = UUID.fromString(rs.getString(1));
                    return new BoardEntry(id, displayName(profiles.get(id)), rs.getInt(2), rs.getInt(3), rs.getLong(4));
                },
                earliest);
        for (BoardEntry run : recent) {
            boards.values().forEach(board -> board.record(run));
        }

        rewardCooldowns.clear();
        db.query("select player, reward, last_at from reward_cooldowns", rs -> {
            rewardCooldowns.computeIfAbsent(UUID.fromString(rs.getString(1)), k -> new ConcurrentHashMap<>())
                    .put(rs.getString(2), rs.getLong(3));
            return null;
        });
    }

    private static String displayName(Profile p) {
        return p == null || p.name == null ? "?" : p.name;
    }

    private Profile ensureProfile(UUID id, String name) {
        Profile existing = profiles.get(id);
        if (existing != null) return existing;
        Profile created = new Profile();
        created.name = name;
        profiles.put(id, created);
        db.execute("insert or ignore into players (uuid, name, games_played) values (?, ?, 0)", id.toString(), name);
        return created;
    }

    /** Keeps the stored name current. Does nothing for players who never played. */
    public void updateName(UUID id, String name) {
        Profile p = profiles.get(id);
        if (p == null || name.equals(p.name)) return;
        p.name = name;
        db.execute("update players set name = ? where uuid = ?", name, id.toString());
        for (Map.Entry<String, BoardEntry> e : p.highscores.entrySet()) {
            e.setValue(e.getValue().withName(name));
            rebuildTop(e.getKey());
        }
        boards.values().forEach(board -> board.rename(id, name));
    }

    // ----- all-time records -----

    public int highScore(UUID id, String area) {
        Profile p = profiles.get(id);
        if (p == null) return 0;
        BoardEntry entry = p.highscores.get(areaKey(area));
        return entry == null ? 0 : entry.score();
    }

    /** Sorted all-time leaderboard of an area ({@code null} = overall). */
    public List<BoardEntry> top(String area) {
        return tops.getOrDefault(areaKey(area), List.of());
    }

    /** Highest all-time score on the server, 0 when nobody has played. */
    public int serverBest() {
        List<BoardEntry> top = top(null);
        return top.isEmpty() ? 0 : top.get(0).score();
    }

    private void rebuildTop(String areaKey) {
        List<BoardEntry> entries = new ArrayList<>();
        for (Profile p : profiles.values()) {
            BoardEntry entry = p.highscores.get(areaKey);
            if (entry != null) entries.add(entry);
        }
        entries.sort(BoardEntry.ORDER);
        tops.put(areaKey, List.copyOf(entries));
    }

    // ----- period boards -----

    public List<BoardEntry> periodTop(Period period) {
        return boards.get(period).top(clock.millis());
    }

    public int periodHighScore(Period period, UUID id) {
        BoardEntry entry = boards.get(period).best(id, clock.millis());
        return entry == null ? 0 : entry.score();
    }

    // ----- games -----

    public int gamesPlayed(UUID id) {
        Profile p = profiles.get(id);
        return p == null ? 0 : p.gamesPlayed;
    }

    public void addGamePlayed(UUID id, String name) {
        Profile p = ensureProfile(id, name);
        p.gamesPlayed++;
        db.execute("update players set games_played = games_played + 1 where uuid = ?", id.toString());
    }

    /** Stores a finished run and updates every board it improves. Runs with score 0 are not kept. */
    public RunResult recordRun(UUID id, String name, String area, int score, int seconds) {
        Profile p = ensureProfile(id, name);
        String areaKey = areaKey(area);
        RunResult result = new RunResult(score(p.highscores.get(areaKey)), score(p.highscores.get(OVERALL)));
        if (score <= 0) return result;

        long now = clock.millis();
        BoardEntry run = new BoardEntry(id, displayName(p), score, seconds, now);
        db.execute("insert into runs (player, area, score, time, ended_at) values (?, ?, ?, ?, ?)",
                id.toString(), areaKey, score, seconds, now);
        boards.values().forEach(board -> board.record(run));
        offerHighscore(p, areaKey, run);
        offerHighscore(p, OVERALL, run);
        return result;
    }

    private static int score(BoardEntry entry) {
        return entry == null ? 0 : entry.score();
    }

    private void offerHighscore(Profile p, String areaKey, BoardEntry run) {
        if (!run.beats(p.highscores.get(areaKey))) return;
        p.highscores.put(areaKey, run);
        db.execute("insert into highscores (player, area, score, time, achieved_at) values (?, ?, ?, ?, ?) "
                        + "on conflict (player, area) do update set "
                        + "score = excluded.score, time = excluded.time, achieved_at = excluded.achieved_at",
                run.player().toString(), areaKey, run.score(), run.time(), run.achievedAt());
        rebuildTop(areaKey);
    }

    /** Deletes all scores and runs of a player. Returns false when the player has no data. */
    public boolean resetPlayer(UUID id) {
        Profile p = profiles.get(id);
        if (p == null) return false;
        List<String> areas = new ArrayList<>(p.highscores.keySet());
        p.highscores.clear();
        areas.forEach(this::rebuildTop);
        boards.values().forEach(board -> board.remove(id));
        db.execute("delete from highscores where player = ?", id.toString());
        db.execute("delete from runs where player = ?", id.toString());
        return true;
    }

    /** Finds a player who has played before by name, ignoring case. */
    public UUID findByName(String name) {
        for (Map.Entry<UUID, Profile> e : profiles.entrySet()) {
            if (name.equalsIgnoreCase(e.getValue().name)) return e.getKey();
        }
        return null;
    }

    // ----- block choice -----

    /** The block a player picked in the selector, or {@code null} for random. */
    public String material(UUID id) {
        Profile p = profiles.get(id);
        return p == null ? null : p.material;
    }

    public void setMaterial(UUID id, String name, String material) {
        Profile p = ensureProfile(id, name);
        p.material = material;
        db.execute("update players set material = ? where uuid = ?", material, id.toString());
    }

    // ----- reward cooldowns -----

    /** Epoch millis when the reward was last given to the player, 0 if never. */
    public long lastReward(UUID id, String reward) {
        Map<String, Long> byReward = rewardCooldowns.get(id);
        return byReward == null ? 0 : byReward.getOrDefault(reward, 0L);
    }

    public void markReward(UUID id, String reward) {
        long now = clock.millis();
        rewardCooldowns.computeIfAbsent(id, k -> new ConcurrentHashMap<>()).put(reward, now);
        db.execute("insert into reward_cooldowns (player, reward, last_at) values (?, ?, ?) "
                        + "on conflict (player, reward) do update set last_at = excluded.last_at",
                id.toString(), reward, now);
    }

    public long now() {
        return clock.millis();
    }
}
