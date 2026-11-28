package us.ajg0702.parkour.game;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * A position stored in positions.yml as {@code world,x,y,z[,yaw,pitch]}.
 * Keeps the world by name so an area can be loaded before its world is.
 */
public record Loc(String world, double x, double y, double z, float yaw, float pitch) {

    public static Loc of(Location l) {
        String world = l.getWorld() == null ? "" : l.getWorld().getName();
        return new Loc(world, l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }

    public static Loc ofBlock(String world, int x, int y, int z) {
        return new Loc(world, x, y, z, 0, 0);
    }

    /** @throws IllegalArgumentException if the text is not a stored position */
    public static Loc parse(String raw) {
        if (raw == null) return null;
        String[] parts = raw.split(",");
        if (parts.length != 4 && parts.length != 6) {
            throw new IllegalArgumentException("Expected world,x,y,z[,yaw,pitch] but got '" + raw + "'");
        }
        float yaw = parts.length == 6 ? Float.parseFloat(parts[4]) : 0;
        float pitch = parts.length == 6 ? Float.parseFloat(parts[5]) : 0;
        return new Loc(parts[0], Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
                Double.parseDouble(parts[3]), yaw, pitch);
    }

    public String format() {
        return world + "," + number(x) + "," + number(y) + "," + number(z) + "," + yaw + "," + pitch;
    }

    private static String number(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    public int blockX() {
        return (int) Math.floor(x);
    }

    public int blockY() {
        return (int) Math.floor(y);
    }

    public int blockZ() {
        return (int) Math.floor(z);
    }

    /** @return the Bukkit location, or null while the world is not loaded */
    public Location toLocation() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, x, y, z, yaw, pitch);
    }

    public String coords() {
        return blockX() + ", " + blockY() + ", " + blockZ();
    }
}
