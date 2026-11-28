package us.ajg0702.parkour.stats;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import us.ajg0702.parkour.stats.StatsService.RunResult;
import us.ajg0702.parkour.storage.Database;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs against a real SQLite file; "restart" closes it and loads a fresh service from it. */
class StatsServiceTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final UUID ANNA = new UUID(0, 1);
    private static final UUID BEN = new UUID(0, 2);

    @TempDir
    Path dir;

    private MutableClock clock;
    private Database db;
    private StatsService stats;

    private static ZonedDateTime time(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, PRAGUE);
    }

    @BeforeEach
    void open() throws SQLException {
        // Saturday 28 Nov 2026, 09:00
        clock = new MutableClock(time(28, 9, 0));
        start();
    }

    @AfterEach
    void close() {
        db.close();
    }

    private void start() throws SQLException {
        db = new Database(dir.resolve("parkour.db"), Logger.getLogger("test"));
        stats = new StatsService(db, clock, PRAGUE, DayOfWeek.MONDAY, 60);
        stats.load();
    }

    private void restart() throws SQLException {
        db.close();
        start();
    }

    private static List<String> names(List<BoardEntry> entries) {
        return entries.stream().map(BoardEntry::name).toList();
    }

    @Test
    void aRunBelowThePersonalRecordStillCountsForToday() throws SQLException {
        // The bug that started all this: a record of 58 from an earlier day,
        // and a run of 15 today that never showed up on the daily board.
        clock.set(time(20, 18, 0));
        stats.recordRun(ANNA, "Anna", "parkour", 58, 91);
        clock.set(time(28, 9, 47));
        RunResult result = stats.recordRun(ANNA, "Anna", "parkour", 15, 20);

        assertEquals(58, result.previousOverallBest());
        assertEquals(58, stats.highScore(ANNA, null));
        assertEquals(15, stats.periodHighScore(Period.DAILY, ANNA));
        assertEquals(15, stats.periodTop(Period.DAILY).get(0).score());
        assertEquals(15, stats.periodTop(Period.WEEKLY).get(0).score());
        assertEquals(58, stats.periodTop(Period.MONTHLY).get(0).score());
        assertEquals(58, stats.top(null).get(0).score());
    }

    @Test
    void boardsSurviveARestart() throws SQLException {
        stats.addGamePlayed(ANNA, "Anna");
        stats.recordRun(ANNA, "Anna", "parkour", 22, 30);
        clock.plusSeconds(60);
        stats.addGamePlayed(BEN, "Ben");
        stats.recordRun(BEN, "Ben", "parkour", 31, 45);
        clock.plusSeconds(60);
        stats.addGamePlayed(ANNA, "Anna");
        stats.recordRun(ANNA, "Anna", "parkour", 9, 12);

        List<BoardEntry> dailyBefore = stats.periodTop(Period.DAILY);
        List<BoardEntry> topBefore = stats.top(null);

        // the morning restart happens a few hours later, same day
        clock.set(time(28, 15, 0));
        restart();

        assertEquals(dailyBefore, stats.periodTop(Period.DAILY));
        assertEquals(dailyBefore, stats.periodTop(Period.WEEKLY));
        assertEquals(topBefore, stats.top(null));
        assertEquals(topBefore, stats.top("parkour"));
        assertEquals(List.of("Ben", "Anna"), names(stats.periodTop(Period.DAILY)));
        assertEquals(22, stats.highScore(ANNA, "parkour"));
        assertEquals(2, stats.gamesPlayed(ANNA));
        assertEquals(1, stats.gamesPlayed(BEN));
    }

    @Test
    void aRestartAfterMidnightLoadsOnlyTheNewDay() throws SQLException {
        clock.set(time(28, 23, 30));
        stats.recordRun(ANNA, "Anna", "parkour", 40, 60);

        // restart at 03:52 on Sunday
        clock.set(time(29, 3, 52));
        restart();

        assertTrue(stats.periodTop(Period.DAILY).isEmpty());
        assertEquals(0, stats.periodHighScore(Period.DAILY, ANNA));
        assertEquals(List.of("Anna"), names(stats.periodTop(Period.WEEKLY)));
        assertEquals(40, stats.highScore(ANNA, null));
    }

    @Test
    void dailyBoardEmptiesAtMidnightWhileTheServerKeepsRunning() {
        clock.set(time(28, 23, 59));
        stats.recordRun(ANNA, "Anna", "parkour", 40, 60);
        assertEquals(1, stats.periodTop(Period.DAILY).size());

        clock.set(time(29, 0, 0));
        assertTrue(stats.periodTop(Period.DAILY).isEmpty());
        assertEquals(1, stats.periodTop(Period.WEEKLY).size());

        // Monday: new week
        clock.set(time(30, 0, 0));
        assertTrue(stats.periodTop(Period.WEEKLY).isEmpty());
        assertEquals(1, stats.periodTop(Period.MONTHLY).size());
    }

    @Test
    void overallIsTheBestAcrossAreas() {
        stats.recordRun(ANNA, "Anna", "easy", 30, 40);
        clock.plusSeconds(60);
        stats.recordRun(ANNA, "Anna", "hard", 12, 40);

        assertEquals(30, stats.highScore(ANNA, "easy"));
        assertEquals(12, stats.highScore(ANNA, "hard"));
        assertEquals(30, stats.highScore(ANNA, null));
        assertEquals(30, stats.highScore(ANNA, "EASY"));
        assertEquals(0, stats.highScore(BEN, null));
        assertEquals(30, stats.serverBest());
    }

    @Test
    void runsWithoutAJumpAreNotKept() throws SQLException {
        stats.addGamePlayed(ANNA, "Anna");
        stats.recordRun(ANNA, "Anna", "parkour", 0, 3);
        restart();

        assertTrue(stats.periodTop(Period.DAILY).isEmpty());
        assertTrue(stats.top(null).isEmpty());
        assertEquals(1, stats.gamesPlayed(ANNA));
    }

    @Test
    void resetRemovesAPlayerEverywhere() throws SQLException {
        stats.recordRun(ANNA, "Anna", "parkour", 22, 30);
        stats.recordRun(BEN, "Ben", "parkour", 10, 30);

        assertEquals(ANNA, stats.findByName("anna"));
        assertTrue(stats.resetPlayer(ANNA));
        assertFalse(stats.resetPlayer(new UUID(9, 9)));
        assertNull(stats.findByName("nobody"));

        restart();
        assertEquals(List.of("Ben"), names(stats.top(null)));
        assertEquals(List.of("Ben"), names(stats.periodTop(Period.DAILY)));
        assertEquals(0, stats.highScore(ANNA, null));
    }

    @Test
    void rewardCooldownsSurviveARestart() throws SQLException {
        assertEquals(0, stats.lastReward(ANNA, "exceptions.50"));
        stats.markReward(ANNA, "exceptions.50");
        long given = clock.millis();

        clock.plusSeconds(3600);
        restart();

        assertEquals(given, stats.lastReward(ANNA, "exceptions.50"));
        assertEquals(0, stats.lastReward(BEN, "exceptions.50"));
    }

    @Test
    void blockChoiceAndNameChangesArePersisted() throws SQLException {
        stats.setMaterial(ANNA, "Anna", "YELLOW_WOOL");
        stats.recordRun(ANNA, "Anna", "parkour", 5, 9);
        stats.updateName(ANNA, "Anička");
        assertEquals(List.of("Anička"), names(stats.top(null)));
        assertEquals(List.of("Anička"), names(stats.periodTop(Period.DAILY)));

        restart();
        assertEquals("YELLOW_WOOL", stats.material(ANNA));
        assertEquals(List.of("Anička"), names(stats.top(null)));
        assertEquals(List.of("Anička"), names(stats.periodTop(Period.DAILY)));

        stats.setMaterial(ANNA, "Anička", null);
        restart();
        assertNull(stats.material(ANNA));
    }

    @Test
    void oldRunsArePrunedButRecordsStay() throws SQLException {
        clock.set(ZonedDateTime.of(2026, 8, 1, 12, 0, 0, 0, PRAGUE));
        stats.recordRun(ANNA, "Anna", "parkour", 70, 120);

        clock.set(time(28, 9, 0));
        restart();

        assertEquals(0, db.query("select id from runs", rs -> rs.getInt(1)).size());
        assertEquals(70, stats.highScore(ANNA, null));
    }

    @Test
    void sameScoreInLessTimeImprovesTheRecord() {
        stats.recordRun(ANNA, "Anna", "parkour", 20, 50);
        clock.plusSeconds(120);
        stats.recordRun(ANNA, "Anna", "parkour", 20, 35);
        clock.plusSeconds(120);
        stats.recordRun(ANNA, "Anna", "parkour", 20, 44);

        assertEquals(35, stats.top(null).get(0).time());
        assertEquals(35, stats.periodTop(Period.DAILY).get(0).time());
    }
}
