package us.ajg0702.parkour.game;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import us.ajg0702.parkour.storage.Database;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps a player's inventory while they are in parkour (when parkour-inventory is on).
 *
 * The inventory normally comes back from memory. A copy is also written to
 * pending-inventories/ so that it survives a crash; such leftovers are handed back
 * the next time the player joins.
 */
public final class InventoryStore {

    private final File dir;
    private final Database db;
    private final Logger logger;
    private final Set<UUID> leftovers = new HashSet<>();

    public InventoryStore(File dir, Database db, Logger logger) {
        this.dir = dir;
        this.db = db;
        this.logger = logger;
        File[] files = dir.listFiles((d, name) -> name.endsWith(".yml"));
        if (files != null) {
            for (File f : files) {
                try {
                    leftovers.add(UUID.fromString(f.getName().substring(0, f.getName().length() - 4)));
                } catch (IllegalArgumentException ignored) {
                    // not one of ours
                }
            }
        }
        if (!leftovers.isEmpty()) {
            logger.info(leftovers.size() + " inventories were not returned before the last shutdown;"
                    + " they will be restored when those players join.");
        }
    }

    private File file(UUID id) {
        return new File(dir, id + ".yml");
    }

    /** Takes the player's items and returns them for safekeeping in the session. */
    public ItemStack[] take(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("contents", Arrays.asList(contents));
        String text = yaml.saveToString();
        File target = file(player.getUniqueId());
        db.submit(() -> {
            try {
                Files.createDirectories(dir.toPath());
                Files.writeString(target.toPath(), text, StandardCharsets.UTF_8);
            } catch (IOException e) {
                logger.log(Level.WARNING, "Could not write the inventory backup " + target.getName(), e);
            }
        });
        player.getInventory().clear();
        return contents;
    }

    public void giveBack(Player player, ItemStack[] contents) {
        player.getInventory().setContents(contents);
        File target = file(player.getUniqueId());
        db.submit(() -> {
            try {
                Files.deleteIfExists(target.toPath());
            } catch (IOException e) {
                logger.log(Level.WARNING, "Could not delete the inventory backup " + target.getName(), e);
            }
        });
    }

    /** Restores an inventory left behind by a crash. Call when a player joins. */
    public void restoreLeftover(Player player) {
        if (!leftovers.remove(player.getUniqueId())) return;
        File source = file(player.getUniqueId());
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(source);
        List<?> stored = yaml.getList("contents");
        if (stored == null) {
            logger.warning("Inventory backup " + source.getName() + " is unreadable, leaving it in place.");
            return;
        }
        ItemStack[] contents = new ItemStack[stored.size()];
        for (int i = 0; i < contents.length; i++) {
            contents[i] = stored.get(i) instanceof ItemStack item ? item : null;
        }
        giveBack(player, contents);
        logger.info("Restored the inventory of " + player.getName() + " from a backup.");
    }
}
