package us.ajg0702.parkour.game;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import us.ajg0702.parkour.game.JumpGenerator.Pos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One player's running game. Only the server thread changes it. */
public final class Session {

    final Player player;
    final Area area;
    final World world;
    final long startedAt;

    /** Blocks of the course in order; index 0 is the one the player stands on, index 1 the next goal. */
    final List<Pos> jumps = new ArrayList<>();
    final Map<Pos, Material> placed = new HashMap<>();
    final List<String> queuedCommands = new ArrayList<>();

    volatile int score;
    long lastMoveAt;
    int previousBest;
    Material fixedBlock;
    ItemStack[] savedInventory;
    boolean teleporting;
    boolean serverRecordRewarded;
    boolean ended;

    Session(Player player, Area area, World world, long now) {
        this.player = player;
        this.area = area;
        this.world = world;
        this.startedAt = now;
        this.lastMoveAt = now;
    }

    public Player getPlayer() {
        return player;
    }

    public Area getArea() {
        return area;
    }

    public int getScore() {
        return score;
    }

    /** The player's record when the game started (per area or overall, depending on the config). */
    public int getPreviousBest() {
        return previousBest;
    }

    public boolean isServerRecordRewarded() {
        return serverRecordRewarded;
    }

    public void setServerRecordRewarded(boolean rewarded) {
        this.serverRecordRewarded = rewarded;
    }

    /** Queues a command to run when the game ends. */
    public void queueCommands(List<String> commands) {
        queuedCommands.addAll(commands);
    }
}
