package us.ajg0702.parkour.papi;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import us.ajg0702.parkour.AjParkourPlugin;
import us.ajg0702.parkour.config.Messages;
import us.ajg0702.parkour.game.Area;
import us.ajg0702.parkour.game.Session;
import us.ajg0702.parkour.stats.BoardEntry;
import us.ajg0702.parkour.stats.StatsService;

import java.util.List;

/**
 * The {@code %ajpk_...%} placeholders. Everything is answered from memory, so requests are
 * cheap and may come from any thread and for offline players.
 */
public final class ParkourExpansion extends PlaceholderExpansion {

    private final AjParkourPlugin plugin;

    public ParkourExpansion(AjParkourPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "ajpk";
    }

    @Override
    public String getAuthor() {
        return String.join(", ", plugin.getDescription().getAuthors());
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        PlaceholderQuery query = PlaceholderQuery.parse(params);
        if (query == null) return null;

        StatsService stats = plugin.stats();
        Messages msgs = plugin.messages();
        switch (query.kind()) {
            case TOP -> {
                List<BoardEntry> board = query.period() == null
                        ? stats.top(query.area())
                        : stats.periodTop(query.period());
                if (query.position() > board.size()) return msgs.get("placeholders.stats.no-data");
                BoardEntry entry = board.get(query.position() - 1);
                return switch (query.field()) {
                    case "name" -> entry.name();
                    case "score" -> Integer.toString(entry.score());
                    default -> msgs.time(entry.time());
                };
            }
            case HIGHSCORE -> {
                if (player == null) return "0";
                int score = query.period() == null
                        ? stats.highScore(player.getUniqueId(), query.area())
                        : stats.periodHighScore(query.period(), player.getUniqueId());
                return Integer.toString(score);
            }
            case GAMES_PLAYED -> {
                return player == null ? "0" : Integer.toString(stats.gamesPlayed(player.getUniqueId()));
            }
            case CURRENT -> {
                Session session = player == null ? null : plugin.games().session(player.getUniqueId());
                return session == null ? msgs.get("placeholders.current.no-data") : Integer.toString(session.getScore());
            }
            case JUMPING -> {
                if (query.area() == null) return Integer.toString(plugin.games().sessions().size());
                Area area = plugin.areas().area(query.area());
                return area == null ? "0" : Integer.toString(plugin.games().playersIn(area));
            }
        }
        return null;
    }
}
