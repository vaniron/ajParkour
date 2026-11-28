package us.ajg0702.parkour.rewards;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import us.ajg0702.parkour.AjParkourPlugin;
import us.ajg0702.parkour.api.events.PlayerEndParkourEvent;
import us.ajg0702.parkour.api.events.PlayerStartParkourEvent;
import us.ajg0702.parkour.config.Messages;
import us.ajg0702.parkour.game.Session;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * rewards.yml: messages and commands for reaching scores.
 *
 * "intervals" fire every N jumps, "exceptions" at one exact score, and "specials" on
 * start, end and when the server record falls. In commands, {PLAYER} and {SCORE} are
 * filled in and a leading [p] runs the command as the player instead of the console.
 */
public final class Rewards implements Listener {

    private record Reward(String key, int number, String message, List<String> commands,
                          Set<String> onlyAreas, Set<String> notAreas,
                          String permission, boolean firstTimeOnly, int cooldownSeconds) {

        boolean appliesIn(String area) {
            return !notAreas.contains(area) && (onlyAreas.isEmpty() || onlyAreas.contains(area));
        }

        boolean allowedFor(Player player) {
            if (permission.isEmpty()) return true;
            if (permission.startsWith("!")) return !player.hasPermission(permission.substring(1));
            return player.hasPermission(permission);
        }
    }

    private record Special(String message, List<String> commands) {
        static final Special NONE = new Special("", List.of());
    }

    private final AjParkourPlugin plugin;
    private List<Reward> intervals = List.of();
    private List<Reward> exceptions = List.of();
    private Special serverRecord = Special.NONE;
    private Special start = Special.NONE;
    private Special end = Special.NONE;

    public Rewards(AjParkourPlugin plugin) {
        this.plugin = plugin;
    }

    public void load(ConfigurationSection config) {
        intervals = rewards(config.getConfigurationSection("intervals"), "intervals");
        exceptions = rewards(config.getConfigurationSection("exceptions"), "exceptions");
        serverRecord = special(config.getConfigurationSection("specials.beat-server-record"));
        start = special(config.getConfigurationSection("specials.start"));
        end = special(config.getConfigurationSection("specials.end"));
    }

    private List<Reward> rewards(ConfigurationSection section, String group) {
        List<Reward> loaded = new ArrayList<>();
        if (section == null) return loaded;
        for (String key : section.getKeys(false)) {
            ConfigurationSection s = section.getConfigurationSection(key);
            if (s == null) continue;
            int number;
            try {
                // "10-vip" style keys allow several rewards for the same score
                number = Integer.parseInt(key.split("-")[0].trim());
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("rewards.yml: '" + group + "." + key + "' does not start with a number.");
                continue;
            }
            if (number <= 0) continue;

            Set<String> only = new HashSet<>();
            Set<String> not = new HashSet<>();
            for (String area : s.getString("areas", "").split(",")) {
                area = area.trim().toLowerCase(Locale.ROOT);
                if (area.isEmpty()) continue;
                if (area.startsWith("!")) not.add(area.substring(1));
                else only.add(area);
            }
            loaded.add(new Reward(group + "." + key, number, Messages.color(s.getString("message", "")),
                    s.getStringList("commands"), only, not, s.getString("permission", "").trim(),
                    s.getBoolean("first-time-only", false), s.getInt("cooldown", 0)));
        }
        return List.copyOf(loaded);
    }

    private static Special special(ConfigurationSection s) {
        if (s == null) return Special.NONE;
        return new Special(Messages.color(s.getString("message", "")), s.getStringList("commands"));
    }

    /** Hands out whatever the player earned with the jump that brought them to their current score. */
    public void onJump(Session session) {
        Player player = session.getPlayer();
        UUID id = player.getUniqueId();
        int score = session.getScore();
        String area = session.getArea().name().toLowerCase(Locale.ROOT);

        if (!session.isServerRecordRewarded()) {
            int record = plugin.stats().serverBest();
            if (record > 0 && score > record) {
                session.setServerRecordRewarded(true);
                give(session, serverRecord.message(), serverRecord.commands(), score);
            }
        }

        for (Reward reward : exceptions) {
            if (reward.number() != score || !reward.appliesIn(area) || !reward.allowedFor(player)) continue;
            if (reward.firstTimeOnly() && score <= plugin.stats().highScore(id, null)) continue;
            if (reward.cooldownSeconds() > 0) {
                long since = plugin.stats().now() - plugin.stats().lastReward(id, reward.key());
                if (since < reward.cooldownSeconds() * 1000L) continue;
                plugin.stats().markReward(id, reward.key());
            }
            give(session, reward.message(), reward.commands(), score);
            break;
        }

        for (Reward reward : intervals) {
            if (score % reward.number() != 0 || !reward.appliesIn(area) || !reward.allowedFor(player)) continue;
            give(session, reward.message(), reward.commands(), score);
        }
    }

    private void give(Session session, String message, List<String> commands, int score) {
        Player player = session.getPlayer();
        if (!message.isEmpty()) {
            player.sendMessage(message.replace("{SCORE}", Integer.toString(score)));
        }
        if (commands.isEmpty()) return;
        List<String> filled = fill(commands, score);
        if (plugin.settings().rewardCommandsWhenEarned()) {
            run(filled, player);
        } else {
            session.queueCommands(filled);
        }
    }

    private static List<String> fill(List<String> commands, int score) {
        List<String> filled = new ArrayList<>(commands.size());
        for (String command : commands) {
            filled.add(command.replace("{SCORE}", Integer.toString(score)));
        }
        return filled;
    }

    @EventHandler
    public void onStart(PlayerStartParkourEvent e) {
        Player player = e.getPlayer();
        if (!start.message().isEmpty()) {
            player.sendMessage(plugin.messages().placeholders(start.message(), player));
        }
        run(start.commands(), player);
    }

    @EventHandler
    public void onEnd(PlayerEndParkourEvent e) {
        Player player = e.getPlayer();
        String score = Integer.toString(e.getFallScore());
        if (!end.message().isEmpty()) {
            player.sendMessage(plugin.messages().placeholders(end.message().replace("{SCORE}", score), player));
        }
        run(fill(end.commands(), e.getFallScore()), player);
    }

    /**
     * Runs reward commands for a player. A command that fails is logged and skipped: it belongs to
     * another plugin and must not stop the game from ending or the remaining commands from running.
     */
    public void run(List<String> commands, Player player) {
        for (String raw : commands) {
            if (raw == null) continue;
            String command = raw.trim();
            boolean asPlayer = command.startsWith("[p]");
            if (asPlayer) command = command.substring(3).trim();
            if (command.startsWith("/")) command = command.substring(1);
            if (command.isEmpty()) continue;
            command = command.replace("{PLAYER}", player.getName());
            try {
                Bukkit.dispatchCommand(asPlayer ? player : Bukkit.getConsoleSender(), command);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Reward command failed: /" + command, e);
            }
        }
    }
}
