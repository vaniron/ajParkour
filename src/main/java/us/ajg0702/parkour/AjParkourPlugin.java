package us.ajg0702.parkour;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import us.ajg0702.parkour.command.ParkourCommand;
import us.ajg0702.parkour.config.Messages;
import us.ajg0702.parkour.config.Settings;
import us.ajg0702.parkour.game.AreaStore;
import us.ajg0702.parkour.game.GameManager;
import us.ajg0702.parkour.game.InventoryStore;
import us.ajg0702.parkour.game.JumpSettings;
import us.ajg0702.parkour.papi.ParkourExpansion;
import us.ajg0702.parkour.rewards.Rewards;
import us.ajg0702.parkour.selector.BlockSelector;
import us.ajg0702.parkour.stats.StatsService;
import us.ajg0702.parkour.storage.Database;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;

public final class AjParkourPlugin extends JavaPlugin {

    /** Files that {@code /ajpk reload} can re-read. */
    public static final List<String> RELOADABLE = List.of("config", "areas", "messages", "blocks", "rewards", "jumps");

    private Database database;
    private Settings settings;
    private Messages messages;
    private JumpSettings jumpSettings;
    private StatsService stats;
    private AreaStore areas;
    private GameManager games;
    private InventoryStore inventories;
    private BlockSelector selector;
    private Rewards rewards;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = Settings.load(getConfig(), getLogger());

        try {
            database = new Database(new File(getDataFolder(), "parkour.db").toPath(), getLogger());
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Could not open parkour.db, disabling.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        boolean papi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
        messages = new Messages(papi);
        selector = new BlockSelector(this);
        rewards = new Rewards(this);
        areas = new AreaStore(new File(getDataFolder(), "positions.yml"), getLogger());
        for (String file : RELOADABLE) {
            if (!file.equals("config")) reload(file);
        }

        stats = new StatsService(database, Clock.systemUTC(), settings.zone(), settings.weekStart(), settings.runHistoryDays());
        stats.load();

        inventories = new InventoryStore(new File(getDataFolder(), "pending-inventories"), database, getLogger());
        games = new GameManager(this, database);
        games.cleanUpLeftoverBlocks();
        games.startTimer();

        Bukkit.getPluginManager().registerEvents(games, this);
        Bukkit.getPluginManager().registerEvents(selector, this);
        Bukkit.getPluginManager().registerEvents(rewards, this);

        ParkourCommand command = new ParkourCommand(this);
        Objects.requireNonNull(getCommand("ajparkour")).setExecutor(command);
        Objects.requireNonNull(getCommand("ajparkour")).setTabCompleter(command);

        if (papi) {
            new ParkourExpansion(this).register();
        }
        getLogger().info("Loaded " + areas.areas().size() + " area(s), " + stats.top(null).size() + " player record(s).");
    }

    @Override
    public void onDisable() {
        try {
            if (games != null) {
                getLogger().info("Ending running games and saving scores.");
                games.endAll();
            }
        } finally {
            // Whatever happened above, the writes already queued must reach the file.
            if (database != null) {
                database.close();
            }
        }
    }

    /**
     * Re-reads one of the {@link #RELOADABLE} files.
     *
     * @return false if the name is not a reloadable file
     */
    public boolean reload(String what) {
        switch (what) {
            case "config" -> {
                reloadConfig();
                settings = Settings.load(getConfig(), getLogger());
                selector.load(yaml("blocks.yml", false));
            }
            case "areas" -> areas.reload();
            case "messages" -> messages.load(yaml("messages.yml", true));
            case "blocks" -> selector.load(yaml("blocks.yml", false));
            case "rewards" -> rewards.load(yaml("rewards.yml", false));
            case "jumps" -> jumpSettings = new JumpSettings(yaml("jumps.yml", true));
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Loads a data-folder file, creating it from the bundled copy if it does not exist.
     *
     * @param fillMissing take keys missing from the file from the bundled copy. Right for texts and
     *                    numbers; wrong for lists of things (rewards, blocks), where a removed entry
     *                    must stay removed.
     */
    private YamlConfiguration yaml(String name, boolean fillMissing) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) {
            saveResource(name, false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        InputStream bundled = fillMissing ? getResource(name) : null;
        if (bundled != null) {
            loaded.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(bundled, StandardCharsets.UTF_8)));
            loaded.options().copyDefaults(true);
        }
        return loaded;
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public JumpSettings jumpSettings() {
        return jumpSettings;
    }

    public StatsService stats() {
        return stats;
    }

    public AreaStore areas() {
        return areas;
    }

    public GameManager games() {
        return games;
    }

    public InventoryStore inventories() {
        return inventories;
    }

    public BlockSelector selector() {
        return selector;
    }

    public Rewards rewards() {
        return rewards;
    }
}
