package us.ajg0702.parkour.papi;

import org.junit.jupiter.api.Test;
import us.ajg0702.parkour.papi.PlaceholderQuery.Kind;
import us.ajg0702.parkour.stats.Period;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PlaceholderQueryTest {

    @Test
    void allTimeTop() {
        assertEquals(new PlaceholderQuery(Kind.TOP, null, "name", 1, null), PlaceholderQuery.parse("stats_top_name_1"));
        assertEquals(new PlaceholderQuery(Kind.TOP, null, "score", 10, null), PlaceholderQuery.parse("stats_top_score_10"));
        assertEquals(new PlaceholderQuery(Kind.TOP, null, "time", 3, null), PlaceholderQuery.parse("stats_top_time_3"));
    }

    @Test
    void areaNamesMayContainUnderscores() {
        assertEquals(new PlaceholderQuery(Kind.TOP, null, "name", 2, "sky_park"),
                PlaceholderQuery.parse("stats_top_name_2_sky_park"));
        assertEquals(new PlaceholderQuery(Kind.HIGHSCORE, null, null, 0, "sky_park"),
                PlaceholderQuery.parse("stats_highscore_sky_park"));
        assertEquals(new PlaceholderQuery(Kind.JUMPING, null, null, 0, "sky_park"),
                PlaceholderQuery.parse("jumping_sky_park"));
    }

    @Test
    void periodTop() {
        assertEquals(new PlaceholderQuery(Kind.TOP, Period.DAILY, "name", 1, null), PlaceholderQuery.parse("daily_top_name_1"));
        assertEquals(new PlaceholderQuery(Kind.TOP, Period.WEEKLY, "score", 7, null), PlaceholderQuery.parse("weekly_top_score_7"));
        assertEquals(new PlaceholderQuery(Kind.TOP, Period.MONTHLY, "time", 2, null), PlaceholderQuery.parse("monthly_top_time_2"));
    }

    @Test
    void playerValues() {
        assertEquals(new PlaceholderQuery(Kind.HIGHSCORE, null, null, 0, null), PlaceholderQuery.parse("stats_highscore"));
        assertEquals(new PlaceholderQuery(Kind.HIGHSCORE, Period.DAILY, null, 0, null), PlaceholderQuery.parse("daily_highscore"));
        assertEquals(new PlaceholderQuery(Kind.GAMES_PLAYED, null, null, 0, null), PlaceholderQuery.parse("stats_gamesplayed"));
        assertEquals(new PlaceholderQuery(Kind.CURRENT, null, null, 0, null), PlaceholderQuery.parse("current"));
        assertEquals(new PlaceholderQuery(Kind.JUMPING, null, null, 0, null), PlaceholderQuery.parse("jumping"));
    }

    @Test
    void legacyNocacheSuffixIsAccepted() {
        assertEquals(PlaceholderQuery.parse("stats_top_name_1"), PlaceholderQuery.parse("stats_top_name_1_nocache"));
    }

    @Test
    void rejectsWhatItDoesNotKnow() {
        assertNull(PlaceholderQuery.parse("stats_top_name_0"));
        assertNull(PlaceholderQuery.parse("stats_top_name"));
        assertNull(PlaceholderQuery.parse("yearly_top_name_1"));
        assertNull(PlaceholderQuery.parse("something_else"));
    }
}
