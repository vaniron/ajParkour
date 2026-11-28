package us.ajg0702.parkour.papi;

import us.ajg0702.parkour.stats.Period;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A parsed {@code %ajpk_...%} placeholder.
 *
 * <pre>
 * stats_top_{name|score|time}_N[_area]      all-time leaderboard
 * stats_highscore[_area]                    the player's all-time best
 * stats_gamesplayed                         the player's number of games
 * {daily|weekly|monthly}_top_{name|score|time}_N   leaderboard of the current period
 * {daily|weekly|monthly}_highscore          the player's best run in the current period
 * current                                   the player's score in the running game
 * jumping[_area]                            number of players currently playing
 * </pre>
 *
 * @param period   null for all-time
 * @param field    name, score or time for TOP queries
 * @param position 1-based leaderboard position for TOP queries
 * @param area     area name, or null for overall
 */
public record PlaceholderQuery(Kind kind, Period period, String field, int position, String area) {

    public enum Kind {
        TOP, HIGHSCORE, GAMES_PLAYED, CURRENT, JUMPING
    }

    private static final Pattern TOP = Pattern.compile("stats_top_(name|score|time)_([1-9][0-9]{0,5})(?:_(.+))?");
    private static final Pattern PERIOD_TOP =
            Pattern.compile("(daily|weekly|monthly)_top_(name|score|time)_([1-9][0-9]{0,5})");
    private static final Pattern PERIOD_HIGHSCORE = Pattern.compile("(daily|weekly|monthly)_highscore");
    private static final Pattern HIGHSCORE = Pattern.compile("stats_highscore(?:_(.+))?");
    private static final Pattern JUMPING = Pattern.compile("jumping(?:_(.+))?");

    /** @return the query, or null if the text is not one of this plugin's placeholders */
    public static PlaceholderQuery parse(String params) {
        String id = params.replace("_nocache", "");

        if (id.equals("current")) return new PlaceholderQuery(Kind.CURRENT, null, null, 0, null);
        if (id.equals("stats_gamesplayed")) return new PlaceholderQuery(Kind.GAMES_PLAYED, null, null, 0, null);

        Matcher m = TOP.matcher(id);
        if (m.matches()) {
            return new PlaceholderQuery(Kind.TOP, null, m.group(1), Integer.parseInt(m.group(2)), m.group(3));
        }
        m = PERIOD_TOP.matcher(id);
        if (m.matches()) {
            return new PlaceholderQuery(Kind.TOP, Period.fromKey(m.group(1)), m.group(2), Integer.parseInt(m.group(3)), null);
        }
        m = PERIOD_HIGHSCORE.matcher(id);
        if (m.matches()) {
            return new PlaceholderQuery(Kind.HIGHSCORE, Period.fromKey(m.group(1)), null, 0, null);
        }
        m = HIGHSCORE.matcher(id);
        if (m.matches()) {
            return new PlaceholderQuery(Kind.HIGHSCORE, null, null, 0, m.group(1));
        }
        m = JUMPING.matcher(id);
        if (m.matches()) {
            return new PlaceholderQuery(Kind.JUMPING, null, null, 0, m.group(1));
        }
        return null;
    }
}
