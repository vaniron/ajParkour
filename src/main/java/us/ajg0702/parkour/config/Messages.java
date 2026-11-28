package us.ajg0702.parkour.config;

import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** messages.yml with colours and the prefix applied once at load time. */
public final class Messages {

    /** Fragments that are embedded in other text or shown outside chat, so they get no prefix. */
    private static final Set<String> NO_PREFIX = Set.of(
            "prefix",
            "score",
            "placeholders.stats.no-data",
            "placeholders.current.no-data",
            "placeholders.stats.time-format",
            "fall.force.reasons.teleport",
            "fall.force.reasons.afk",
            "periods.daily",
            "periods.weekly",
            "periods.monthly",
            "top.format",
            "list.format",
            "list.none",
            "commands.listareas.format",
            "portals.list.format.area",
            "portals.list.format.no-area",
            "gui.selector.title",
            "gui.selector.items.random.title",
            "gui.selector.items.random.lore",
            "gui.selector.items.selected.lore",
            "gui.selector.items.nextpage.name",
            "gui.selector.items.prevpage.name",
            "items.blockselector.name"
    );

    private final boolean papi;
    private Map<String, String> texts = Map.of();

    public Messages(boolean papi) {
        this.papi = papi;
    }

    /** @param yaml messages.yml with the bundled file set as its defaults */
    public void load(YamlConfiguration yaml) {
        String prefix = yaml.getString("prefix", "");
        Map<String, String> loaded = new HashMap<>();
        for (String key : yaml.getKeys(true)) {
            if (!yaml.isString(key)) continue;
            String raw = yaml.getString(key);
            if (!NO_PREFIX.contains(key)) raw = prefix + raw;
            loaded.put(key, color(raw));
        }
        texts = loaded;
    }

    public String get(String key) {
        String text = texts.get(key);
        return text != null ? text : color("&4| &cChybí zpráva '" + key + "'! &4| ");
    }

    /** Like {@link #get(String)}, with PlaceholderAPI placeholders resolved for the player. */
    public String get(String key, Player player) {
        return placeholders(get(key), player);
    }

    public String placeholders(String text, Player player) {
        if (papi && text.indexOf('%') >= 0) {
            return PapiHook.apply(player, text);
        }
        return text;
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    /** Formats seconds with the configured {@code {m}}/{@code {s}} pattern. */
    public String time(int seconds) {
        return get("placeholders.stats.time-format")
                .replace("{m}", Integer.toString(seconds / 60))
                .replace("{s}", Integer.toString(seconds % 60));
    }
}
