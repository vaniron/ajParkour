package us.ajg0702.parkour.game;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffectType;
import us.ajg0702.parkour.AjParkourPlugin;
import us.ajg0702.parkour.api.events.PlayerEndParkourEvent;
import us.ajg0702.parkour.api.events.PlayerJumpEvent;
import us.ajg0702.parkour.api.events.PlayerStartParkourEvent;
import us.ajg0702.parkour.api.events.PrePlayerStartParkourEvent;
import us.ajg0702.parkour.config.Messages;
import us.ajg0702.parkour.config.Settings;
import us.ajg0702.parkour.game.JumpGenerator.Bounds;
import us.ajg0702.parkour.game.JumpGenerator.Pos;
import us.ajg0702.parkour.stats.StatsService;
import us.ajg0702.parkour.stats.StatsService.RunResult;
import us.ajg0702.parkour.storage.Database;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Runs the games: starting, following the player from block to block, and ending. */
public final class GameManager implements Listener {

    public enum StartResult {
        STARTED, ALREADY_IN, NO_AREAS, AREA_FULL, WORLD_MISSING, NO_SPACE, CANCELLED
    }

    private static final List<PotionEffectType> BLOCKED_EFFECTS = List.of(
            PotionEffectType.SPEED, PotionEffectType.JUMP_BOOST,
            PotionEffectType.LEVITATION, PotionEffectType.SLOW_FALLING);

    /** How close (horizontally, in blocks) the player must be to a block's centre to have reached it. */
    private static final double REACH = 0.8;
    /** A teleport further than this ends the game. */
    private static final double MAX_TELEPORT = 10;
    /** How many random starting spots to try before telling the player there is no room. */
    private static final int START_ATTEMPTS = 5;

    private final AjParkourPlugin plugin;
    private final Database db;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Random random = new Random();

    public GameManager(AjParkourPlugin plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void startTimer() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
    }

    // ----- queries -----

    public boolean inParkour(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    public Session session(UUID player) {
        return sessions.get(player);
    }

    public Collection<Session> sessions() {
        return sessions.values();
    }

    public int playersIn(Area area) {
        int count = 0;
        for (Session s : sessions.values()) {
            if (s.area.name().equals(area.name())) count++;
        }
        return count;
    }

    // ----- starting -----

    /**
     * Starts parkour for a player and tells them why if it cannot start.
     *
     * @param requested the area to play in, or null for the least crowded one
     */
    public StartResult start(Player player, Area requested) {
        Messages msgs = plugin.messages();
        Settings settings = plugin.settings();
        UUID id = player.getUniqueId();

        if (sessions.containsKey(id)) return StartResult.ALREADY_IN;
        List<Area> areas = plugin.areas().areas();
        if (areas.isEmpty()) return StartResult.NO_AREAS;

        Area area = requested != null ? requested : leastCrowded(areas);
        if (playersIn(area) >= area.maxPlayers()) {
            player.sendMessage(msgs.get("areafull", player));
            return StartResult.AREA_FULL;
        }
        World world = Bukkit.getWorld(area.world());
        if (world == null) {
            plugin.getLogger().warning("Area '" + area.name() + "' is in world '" + area.world() + "', which is not loaded.");
            return StartResult.WORLD_MISSING;
        }

        PrePlayerStartParkourEvent pre = new PrePlayerStartParkourEvent(player);
        Bukkit.getPluginManager().callEvent(pre);
        if (pre.isCancelled()) return StartResult.CANCELLED;

        Session s = new Session(player, area, world, System.currentTimeMillis());
        if (!settings.randomBlockEachJump()) {
            s.fixedBlock = plugin.selector().pick(id, area, random);
        }

        // The block under the player, the next goal, and however many extra blocks the config
        // asks to show ahead. A cramped corner of a busy area may have no room; another spot will.
        boolean laidOut = false;
        for (int attempt = 0; attempt < START_ATTEMPTS && !laidOut; attempt++) {
            laidOut = layOutCourse(s, 2 + settings.jumpsAhead());
        }
        if (!laidOut) {
            sendNoSpace(player);
            return StartResult.NO_SPACE;
        }

        sessions.put(id, s);
        StatsService stats = plugin.stats();
        s.previousBest = stats.highScore(id, settings.beginScorePerArea() ? area.name() : null);
        stats.addGamePlayed(id, player.getName());

        if (player.getFoodLevel() <= 6) player.setFoodLevel(7);
        String startKey = s.previousBest > 0 ? "start.score" : "start.first";
        player.sendMessage(msgs.get(startKey, player).replace("{SCORE}", Integer.toString(s.previousBest)));

        Pos first = s.jumps.get(0);
        Location at = player.getLocation();
        s.teleporting = true;
        player.teleport(new Location(world, first.x() + 0.5, first.y() + 1.5, first.z() + 0.5, at.getYaw(), at.getPitch()));
        Bukkit.getScheduler().runTaskLater(plugin, () -> s.teleporting = false, 5);

        playSound(player, settings.startSound(), player.getLocation());

        if (settings.parkourInventory()) {
            s.savedInventory = plugin.inventories().take(player);
            boolean allowed = !settings.selectorItemNeedsPermission() || player.hasPermission("ajparkour.selector");
            if (settings.selectorItem() && allowed) {
                ItemStack chest = new ItemStack(Material.CHEST);
                ItemMeta meta = chest.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName(msgs.get("items.blockselector.name"));
                    chest.setItemMeta(meta);
                }
                player.getInventory().setItem(4, chest);
            }
        }

        clearEffects(player);
        Bukkit.getPluginManager().callEvent(new PlayerStartParkourEvent(s));
        return StartResult.STARTED;
    }

    /** Places the first blocks of a course from a random spot in the area; leaves nothing behind if it fails. */
    private boolean layOutCourse(Session s, int blocks) {
        Pos from = s.area.bounds().randomPos(random);
        for (int i = 0; i < blocks; i++) {
            Optional<Pos> next = nextJump(s, from);
            if (next.isEmpty()) {
                removeBlocks(s);
                return false;
            }
            place(s, next.get());
            from = next.get();
        }
        return true;
    }

    private Area leastCrowded(List<Area> areas) {
        Area best = areas.get(0);
        int fewest = playersIn(best);
        for (Area area : areas) {
            int count = playersIn(area);
            if (count < fewest) {
                best = area;
                fewest = count;
            }
        }
        return best;
    }

    private void sendNoSpace(Player player) {
        Messages msgs = plugin.messages();
        String detail = player.hasPermission("ajparkour.setup")
                ? msgs.get("errors.blocknotair.admin", player).replace("{CMD}", "ajparkour")
                : msgs.get("errors.blocknotair.player", player);
        player.sendMessage(msgs.get("errors.blocknotair.base", player) + "\n" + detail);
    }

    // ----- blocks -----

    private Optional<Pos> nextJump(Session s, Pos from) {
        int size = s.jumps.size();
        int lastDy = size >= 2 ? s.jumps.get(size - 1).y() - s.jumps.get(size - 2).y() : 0;

        List<List<Pos>> others = new ArrayList<>();
        for (Session other : sessions.values()) {
            if (other != s && other.area.name().equals(s.area.name()) && !other.jumps.isEmpty()) {
                others.add(other.jumps);
            }
        }

        World world = s.world;
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        return JumpGenerator.next(from, lastDy,
                plugin.jumpSettings().range(s.area.difficulty(), s.score),
                s.player.getLocation().getYaw(), s.area.bounds(),
                (x, y, z) -> y < minY || y >= maxY || world.getBlockAt(x, y, z).getType().isAir(),
                s.jumps, others, random);
    }

    private void place(Session s, Pos pos) {
        Material material = s.fixedBlock != null ? s.fixedBlock
                : plugin.selector().pick(s.player.getUniqueId(), s.area, random);
        s.world.getBlockAt(pos.x(), pos.y(), pos.z()).setType(material, false);
        s.jumps.add(pos);
        s.placed.put(pos, material);
        // Journal the block so it can be cleaned up if the server dies before the game ends.
        db.execute("insert or ignore into active_blocks (world, x, y, z) values (?, ?, ?, ?)",
                s.world.getName(), pos.x(), pos.y(), pos.z());
    }

    private void remove(Session s, Pos pos) {
        Material material = s.placed.remove(pos);
        if (material == null) return;
        Block block = s.world.getBlockAt(pos.x(), pos.y(), pos.z());
        // Only take back what we put there; someone may have replaced the block meanwhile.
        if (block.getType() == material) {
            block.setType(Material.AIR, false);
        }
        db.execute("delete from active_blocks where world = ? and x = ? and y = ? and z = ?",
                s.world.getName(), pos.x(), pos.y(), pos.z());
    }

    private void removeBlocks(Session s) {
        for (Pos pos : List.copyOf(s.placed.keySet())) {
            remove(s, pos);
        }
        s.jumps.clear();
    }

    /** Removes blocks that a crash left in the world. Call once at startup. */
    public void cleanUpLeftoverBlocks() {
        record Leftover(String world, int x, int y, int z) {
        }
        List<Leftover> leftovers = db.query("select world, x, y, z from active_blocks",
                rs -> new Leftover(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)));
        if (leftovers.isEmpty()) return;

        Set<Material> ours = plugin.selector().materials();
        int removed = 0;
        for (Leftover l : leftovers) {
            World world = Bukkit.getWorld(l.world());
            if (world == null) continue;
            Block block = world.getBlockAt(l.x(), l.y(), l.z());
            if (ours.contains(block.getType())) {
                block.setType(Material.AIR, false);
                removed++;
            }
        }
        db.execute("delete from active_blocks");
        plugin.getLogger().info("Removed " + removed + " parkour blocks left over from an unclean shutdown.");
    }

    // ----- playing -----

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player player = e.getPlayer();
        Location to = e.getTo();
        if (to == null) return;

        Session s = sessions.get(player.getUniqueId());
        if (s == null) {
            checkPortal(player, e.getFrom(), to);
            return;
        }
        s.lastMoveAt = System.currentTimeMillis();
        if (reachedNext(s, to)) {
            madeIt(s);
        } else if (fell(s, to)) {
            end(s, null);
        }
    }

    private boolean reachedNext(Session s, Location at) {
        Pos goal = s.jumps.get(1);
        return Math.abs(at.getX() - (goal.x() + 0.5)) < REACH
                && Math.abs(at.getZ() - (goal.z() + 0.5)) < REACH
                // not while passing underneath the block
                && at.getY() >= goal.y();
    }

    private boolean fell(Session s, Location at) {
        int y = at.getBlockY();
        if (y < s.jumps.get(0).y() - 1 || s.player.isFlying()) return true;
        int highest = Integer.MIN_VALUE;
        for (Pos pos : s.jumps) {
            highest = Math.max(highest, pos.y());
        }
        return y > highest + 3;
    }

    private void madeIt(Session s) {
        Messages msgs = plugin.messages();
        Settings settings = plugin.settings();
        Player player = s.player;

        s.score++;
        remove(s, s.jumps.remove(0));
        Optional<Pos> next = nextJump(s, s.jumps.get(s.jumps.size() - 1));
        if (next.isEmpty()) {
            end(s, null);
            sendNoSpace(player);
            return;
        }
        Pos block = next.get();
        place(s, block);

        String bar = msgs.get("score", player)
                .replace("{SCORE}", Integer.toString(s.score))
                .replace("{HIGHSCORE}", Integer.toString(s.previousBest));
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(bar));

        if (s.previousBest > 0 && s.score == s.previousBest + 1) {
            player.sendMessage(msgs.get("beatrecord-ingame", player).replace("{SCORE}", Integer.toString(s.previousBest)));
        }

        Location blockCentre = new Location(s.world, block.x() + 0.5, block.y() + 0.5, block.z() + 0.5);
        Particle particle = settings.blockParticle();
        if (particle != null && settings.particleCount() > 0) {
            player.spawnParticle(particle, blockCentre, settings.particleCount(), 0.005, 0.001, 0.005);
        }
        playSound(player, settings.jumpSound(), blockCentre);

        plugin.rewards().onJump(s);
        Bukkit.getPluginManager().callEvent(new PlayerJumpEvent(s));
    }

    private static void playSound(Player player, Sound sound, Location at) {
        if (sound != null) player.playSound(at, sound, SoundCategory.MASTER, 1, 1);
    }

    private static void clearEffects(Player player) {
        for (PotionEffectType type : BLOCKED_EFFECTS) {
            if (player.hasPotionEffect(type)) player.removePotionEffect(type);
        }
    }

    /** Once a second: strip movement potions, drop idle players, outline areas in debug mode. */
    private void tick() {
        Settings settings = plugin.settings();
        long now = System.currentTimeMillis();
        long idleLimit = settings.kickTime() * 1000L;
        for (Session s : List.copyOf(sessions.values())) {
            if (!s.player.isOnline()) {
                end(s, null);
                continue;
            }
            clearEffects(s.player);
            if (idleLimit > 0 && now - s.lastMoveAt > idleLimit) {
                end(s, "fall.force.reasons.afk");
            }
        }
        if (settings.debug()) {
            plugin.areas().areas().forEach(GameManager::outline);
        }
    }

    private static void outline(Area area) {
        World world = Bukkit.getWorld(area.world());
        if (world == null) return;
        Bounds b = area.bounds();
        double x1 = b.minX(), y1 = b.minY(), z1 = b.minZ();
        double x2 = b.maxX() + 1, y2 = b.maxY() + 1, z2 = b.maxZ() + 1;
        for (double x = x1; x <= x2; x++) {
            for (double y : new double[]{y1, y2}) {
                for (double z : new double[]{z1, z2}) world.spawnParticle(Particle.FLAME, x, y, z, 1, 0, 0, 0, 0);
            }
        }
        for (double y = y1; y <= y2; y++) {
            for (double x : new double[]{x1, x2}) {
                for (double z : new double[]{z1, z2}) world.spawnParticle(Particle.FLAME, x, y, z, 1, 0, 0, 0, 0);
            }
        }
        for (double z = z1; z <= z2; z++) {
            for (double x : new double[]{x1, x2}) {
                for (double y : new double[]{y1, y2}) world.spawnParticle(Particle.FLAME, x, y, z, 1, 0, 0, 0, 0);
            }
        }
    }

    // ----- ending -----

    /** Ends a player's game if they are in one. */
    public boolean kick(Player player) {
        Session s = sessions.get(player.getUniqueId());
        if (s == null) return false;
        end(s, null);
        return true;
    }

    /** Ends every game. Used while the plugin is disabling, so nothing here may schedule a task. */
    public void endAll() {
        for (Session s : List.copyOf(sessions.values())) {
            try {
                end(s, null);
            } catch (RuntimeException e) {
                // One player's trouble must not cost everyone after them their score.
                plugin.getLogger().log(Level.SEVERE, "Could not end the game of " + s.player.getName() + " cleanly", e);
            }
        }
    }

    /**
     * Ends a game, records the run and puts the player back to normal.
     *
     * @param reasonKey message key explaining a forced end, or null for a plain fall
     */
    private void end(Session s, String reasonKey) {
        if (s.ended) return;
        s.ended = true;
        Player player = s.player;
        UUID id = player.getUniqueId();
        sessions.remove(id);

        Messages msgs = plugin.messages();
        Settings settings = plugin.settings();
        removeBlocks(s);

        if (reasonKey != null) {
            player.sendMessage(msgs.get("fall.force.base", player) + msgs.get(reasonKey));
        }
        player.sendMessage(msgs.get("fall.normal", player).replace("{SCORE}", Integer.toString(s.score)));

        int seconds = (int) ((System.currentTimeMillis() - s.startedAt) / 1000);
        RunResult result = plugin.stats().recordRun(id, player.getName(), s.area.name(), s.score, seconds);
        int previous = settings.beginScorePerArea() ? result.previousAreaBest() : result.previousOverallBest();
        if (previous > 0 && s.score > previous) {
            player.sendMessage(msgs.get("beatrecord", player).replace("{SCORE}", Integer.toString(previous)));
        }

        // The player is usually mid-fall; make sure the landing does not hurt.
        player.setFallDistance(Integer.MIN_VALUE);
        Location fallPos = s.area.fallPos() == null ? null : s.area.fallPos().toLocation();
        if (fallPos != null) {
            player.teleport(fallPos);
        }

        if (s.savedInventory != null) {
            plugin.inventories().giveBack(player, s.savedInventory);
            s.savedInventory = null;
        }

        playSound(player, settings.endSound(), player.getLocation());
        if (!s.queuedCommands.isEmpty()) {
            plugin.rewards().run(s.queuedCommands, player);
        }
        Bukkit.getPluginManager().callEvent(new PlayerEndParkourEvent(player, s.score));
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null || s.teleporting) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null) return;
        boolean sameWorld = from.getWorld() != null && from.getWorld().equals(to.getWorld());
        if (!sameWorld || from.distance(to) > MAX_TELEPORT) {
            end(s, "fall.force.reasons.teleport");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        kick(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Session s = sessions.get(e.getEntity().getUniqueId());
        if (s == null) return;
        // The inventory is ours to give back, so nothing may drop.
        e.setKeepInventory(true);
        e.getDrops().clear();
        end(s, null);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        plugin.stats().updateName(player.getUniqueId(), player.getName());
        plugin.inventories().restoreLeftover(player);
    }

    // ----- portals -----

    private void checkPortal(Player player, Location from, Location to) {
        if (!plugin.settings().portals() || to.getWorld() == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ() && from.getWorld() == to.getWorld()) {
            return;
        }
        Portal portal = plugin.areas().portalAt(to.getWorld().getName(), to.getBlockX(), to.getBlockY(), to.getBlockZ());
        if (portal == null) return;
        start(player, portal.area() == null ? null : plugin.areas().area(portal.area()));
    }

    // ----- keeping players from changing things while they play -----

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (inParkour(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (sessions.containsKey(e.getWhoClicked().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = e.getPlayer();
        if (!inParkour(player)) return;
        if (e.getMaterial() == Material.CHEST && plugin.settings().parkourInventory()) {
            e.setCancelled(true);
            plugin.selector().open(player);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent e) {
        if (!inParkour(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(plugin.messages().get("block.place", e.getPlayer()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (!inParkour(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(plugin.messages().get("block.place", e.getPlayer()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        if (!inParkour(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(plugin.messages().get("block.break", e.getPlayer()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player player) || !inParkour(player)) return;
        if (e.getFoodLevel() <= 6) {
            e.setCancelled(true);
            player.setFoodLevel(7);
        }
    }
}
