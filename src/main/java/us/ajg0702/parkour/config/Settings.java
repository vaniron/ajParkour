package us.ajg0702.parkour.config;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/** config.yml, parsed and validated once per load. Sounds and particles are null when turned off. */
public record Settings(
        boolean randomBlockEachJump,
        Material randomItem,
        Sound jumpSound,
        Sound startSound,
        Sound endSound,
        Particle blockParticle,
        int particleCount,
        int topShown,
        int jumpsAhead,
        boolean rewardCommandsWhenEarned,
        boolean parkourInventory,
        boolean selectorItem,
        boolean selectorItemNeedsPermission,
        Set<String> startDisabledWorlds,
        int kickTime,
        boolean beginScorePerArea,
        boolean portals,
        boolean debug,
        DayOfWeek weekStart,
        ZoneId zone,
        int runHistoryDays
) {

    public static Settings load(ConfigurationSection c, Logger log) {
        Material randomItem = Material.matchMaterial(c.getString("random-item", "VINE"));
        if (randomItem == null || !randomItem.isItem()) {
            log.warning("random-item '" + c.getString("random-item") + "' is not an item, using VINE.");
            randomItem = Material.VINE;
        }

        DayOfWeek weekStart;
        try {
            weekStart = DayOfWeek.valueOf(c.getString("weekly-reset-day", "MONDAY").trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warning("weekly-reset-day '" + c.getString("weekly-reset-day") + "' is not a day of week, using MONDAY.");
            weekStart = DayOfWeek.MONDAY;
        }

        ZoneId zone = ZoneId.systemDefault();
        String rawZone = c.getString("timezone", "").trim();
        if (!rawZone.isEmpty()) {
            try {
                zone = ZoneId.of(rawZone);
            } catch (RuntimeException e) {
                log.warning("timezone '" + rawZone + "' is not valid, using the server's (" + zone + ").");
            }
        }

        Set<String> disabledWorlds = Arrays.stream(c.getString("start-disabled-worlds", "").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());

        return new Settings(
                !"start".equalsIgnoreCase(c.getString("random-block-selection", "each")),
                randomItem,
                sound(c, "jump-sound", log),
                sound(c, "start-sound", log),
                sound(c, "end-sound", log),
                particle(c, log),
                c.getInt("particle-count", 25),
                Math.max(1, c.getInt("top-shown", 10)),
                Math.max(0, c.getInt("jumps-ahead", 1)),
                "earned".equalsIgnoreCase(c.getString("execute-reward-commands", "earned")),
                c.getBoolean("parkour-inventory", false),
                c.getBoolean("enable-block-selector-item", true),
                c.getBoolean("require-permission-for-block-selector-item", false),
                disabledWorlds,
                c.getInt("kick-time", 60),
                c.getBoolean("begin-score-per-area", false),
                c.getBoolean("enable-portals", true),
                c.getBoolean("debug", false),
                weekStart,
                zone,
                c.getInt("run-history-days", 60)
        );
    }

    private static Sound sound(ConfigurationSection c, String key, Logger log) {
        String raw = c.getString(key, "NONE").trim();
        if (raw.isEmpty() || raw.equalsIgnoreCase("NONE")) return null;
        try {
            return Sound.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warning(key + " '" + raw + "' is not a known sound, it will not be played.");
            return null;
        }
    }

    private static Particle particle(ConfigurationSection c, Logger log) {
        String raw = c.getString("new-block-particle", "CLOUD").trim();
        if (raw.isEmpty() || raw.equalsIgnoreCase("NONE")) return null;
        try {
            Particle particle = Particle.valueOf(raw.toUpperCase(Locale.ROOT));
            if (particle.getDataType() != Void.class) {
                log.warning("new-block-particle '" + raw + "' needs extra data and cannot be used.");
                return null;
            }
            return particle;
        } catch (IllegalArgumentException e) {
            log.warning("new-block-particle '" + raw + "' is not a known particle.");
            return null;
        }
    }
}
