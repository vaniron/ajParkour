package us.ajg0702.parkour.selector;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import us.ajg0702.parkour.AjParkourPlugin;
import us.ajg0702.parkour.config.Messages;
import us.ajg0702.parkour.game.Area;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The block palette from blocks.yml and the menu in which players pick their block. */
public final class BlockSelector implements Listener {

    private static final int SIZE = 54;
    private static final int PREVIOUS_SLOT = 0;
    private static final int RANDOM_SLOT = 4;
    private static final int NEXT_SLOT = 8;
    private static final int FIRST_BLOCK_SLOT = 9;
    private static final int PER_PAGE = SIZE - FIRST_BLOCK_SLOT;

    /** A palette entry; an empty area set means it can appear in every area. */
    private record BlockType(Material material, Set<String> areas) {
    }

    private static final class Menu implements InventoryHolder {
        int page;
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final AjParkourPlugin plugin;
    private List<BlockType> palette = List.of();
    /** Where each palette block may be used; an empty set means everywhere. */
    private Map<Material, Set<String>> areasByMaterial = Map.of();
    private List<Material> menuBlocks = List.of();

    public BlockSelector(AjParkourPlugin plugin) {
        this.plugin = plugin;
    }

    /** Entries look like {@code MATERIAL} or {@code MATERIAL;area1,area2}. */
    public void load(ConfigurationSection config) {
        List<BlockType> loaded = new ArrayList<>();
        for (String raw : config.getStringList("blocks")) {
            String[] parts = raw.split(";", 2);
            Material material = Material.matchMaterial(parts[0].trim());
            if (material == null || !material.isBlock() || material.isAir()) {
                plugin.getLogger().warning("blocks.yml: '" + raw + "' is not a block, skipping it.");
                continue;
            }
            Set<String> areas = new HashSet<>();
            if (parts.length == 2) {
                for (String area : parts[1].split(",")) {
                    if (!area.isBlank()) areas.add(area.trim().toLowerCase(Locale.ROOT));
                }
            }
            loaded.add(new BlockType(material, areas));
        }
        if (loaded.isEmpty()) {
            plugin.getLogger().warning("blocks.yml has no usable blocks, falling back to stone.");
            loaded.add(new BlockType(Material.STONE, Set.of()));
        }
        palette = List.copyOf(loaded);

        Map<Material, Set<String>> byMaterial = new EnumMap<>(Material.class);
        for (BlockType type : loaded) {
            Set<String> known = byMaterial.get(type.material());
            if (known == null) {
                byMaterial.put(type.material(), new HashSet<>(type.areas()));
            } else if (type.areas().isEmpty() || known.isEmpty()) {
                // listed once without areas: allowed everywhere
                known.clear();
            } else {
                known.addAll(type.areas());
            }
        }
        areasByMaterial = byMaterial;

        Material randomItem = plugin.settings().randomItem();
        List<Material> forMenu = new ArrayList<>();
        for (BlockType type : loaded) {
            Material m = type.material();
            if (m.isItem() && m != randomItem && !forMenu.contains(m)) forMenu.add(m);
        }
        menuBlocks = List.copyOf(forMenu);
    }

    /** Every material the plugin may place; used to recognise its own leftover blocks. */
    public Set<Material> materials() {
        Set<Material> all = EnumSet.noneOf(Material.class);
        palette.forEach(type -> all.add(type.material()));
        return all;
    }

    /** The block for a player's next jump: their own choice, or a random one valid for the area. */
    public Material pick(UUID player, Area area, Random random) {
        String areaKey = area.name().toLowerCase(Locale.ROOT);
        Material chosen = chosen(player);
        if (chosen != null) {
            Set<String> areas = areasByMaterial.get(chosen);
            // a block limited to other areas falls back to random here
            if (areas.isEmpty() || areas.contains(areaKey)) return chosen;
        }

        List<Material> allowed = new ArrayList<>();
        for (BlockType type : palette) {
            if (type.areas().isEmpty() || type.areas().contains(areaKey)) allowed.add(type.material());
        }
        if (allowed.isEmpty()) return palette.get(0).material();
        return allowed.get(random.nextInt(allowed.size()));
    }

    /**
     * The player's own block, or null when they play with random ones. A block that has since
     * been taken out of blocks.yml no longer counts, so nothing outside the palette is ever placed.
     */
    private Material chosen(UUID player) {
        String raw = plugin.stats().material(player);
        if (raw == null) return null;
        Material material = Material.matchMaterial(raw);
        return material != null && areasByMaterial.containsKey(material) ? material : null;
    }

    public void open(Player player) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, SIZE, plugin.messages().get("gui.selector.title", player));
        render(menu, player);
        player.openInventory(menu.inventory);
    }

    private int lastPage() {
        return Math.max(0, (menuBlocks.size() - 1) / PER_PAGE);
    }

    private void render(Menu menu, Player player) {
        Messages msgs = plugin.messages();
        Inventory inv = menu.inventory;
        inv.clear();
        Material chosen = chosen(player.getUniqueId());

        if (menu.page > 0) {
            inv.setItem(PREVIOUS_SLOT, item(Material.ARROW, msgs.get("gui.selector.items.prevpage.name"), null, false));
        }
        if (menu.page < lastPage()) {
            inv.setItem(NEXT_SLOT, item(Material.ARROW, msgs.get("gui.selector.items.nextpage.name"), null, false));
        }
        inv.setItem(RANDOM_SLOT, item(plugin.settings().randomItem(), msgs.get("gui.selector.items.random.title"),
                msgs.get("gui.selector.items.random.lore"), chosen == null));

        int from = menu.page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && from + i < menuBlocks.size(); i++) {
            Material material = menuBlocks.get(from + i);
            boolean selected = material == chosen;
            inv.setItem(FIRST_BLOCK_SLOT + i,
                    item(material, null, selected ? msgs.get("gui.selector.items.selected.lore") : null, selected));
        }
    }

    private static ItemStack item(Material material, String name, String lore, boolean glow) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (name != null) meta.setDisplayName(name);
            if (lore != null) meta.setLore(Arrays.asList(lore.split("\n")));
            if (glow) meta.setEnchantmentGlintOverride(true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player)) return;

        int slot = e.getRawSlot();
        if (slot < 0 || slot >= SIZE) return;

        if (slot == PREVIOUS_SLOT) {
            if (menu.page > 0) menu.page--;
        } else if (slot == NEXT_SLOT) {
            if (menu.page < lastPage()) menu.page++;
        } else if (slot == RANDOM_SLOT) {
            plugin.stats().setMaterial(player.getUniqueId(), player.getName(), null);
        } else if (slot >= FIRST_BLOCK_SLOT) {
            int index = menu.page * PER_PAGE + slot - FIRST_BLOCK_SLOT;
            if (index >= menuBlocks.size()) return;
            plugin.stats().setMaterial(player.getUniqueId(), player.getName(), menuBlocks.get(index).name());
        } else {
            return;
        }
        render(menu, player);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
