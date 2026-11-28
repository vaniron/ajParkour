package us.ajg0702.parkour.command;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.bukkit.WorldEditPlugin;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import us.ajg0702.parkour.game.Loc;

/** Reads a player's WorldEdit selection. Only loaded when WorldEdit is installed. */
final class WorldEditHook {

    private WorldEditHook() {
    }

    /** @return the two corners of the selection, or null if the player has not selected a full region */
    static Loc[] selection(Player player) {
        WorldEditPlugin worldEdit = (WorldEditPlugin) Bukkit.getPluginManager().getPlugin("WorldEdit");
        if (worldEdit == null) return null;
        LocalSession session = worldEdit.getSession(player);
        if (session.getSelectionWorld() == null) return null;
        try {
            Region region = session.getSelection(session.getSelectionWorld());
            BlockVector3 min = region.getMinimumPoint();
            BlockVector3 max = region.getMaximumPoint();
            String world = session.getSelectionWorld().getName();
            return new Loc[]{
                    Loc.ofBlock(world, max.x(), max.y(), max.z()),
                    Loc.ofBlock(world, min.x(), min.y(), min.z())
            };
        } catch (IncompleteRegionException e) {
            return null;
        }
    }
}
