package us.ajg0702.parkour.api;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import us.ajg0702.parkour.AjParkourPlugin;
import us.ajg0702.parkour.game.GameManager;
import us.ajg0702.parkour.stats.StatsService;

/** Entry point for other plugins. The class keeps its historical (misspelled) name. */
public final class AjPakour {

    private AjPakour() {
    }

    private static AjParkourPlugin plugin() {
        return JavaPlugin.getPlugin(AjParkourPlugin.class);
    }

    public static GameManager getManager() {
        return plugin().games();
    }

    public static boolean playerInParkour(Player player) {
        return plugin().games().inParkour(player);
    }

    public static StatsService getStats() {
        return plugin().stats();
    }
}
