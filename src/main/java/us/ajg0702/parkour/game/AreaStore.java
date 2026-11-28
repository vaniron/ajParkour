package us.ajg0702.parkour.game;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Areas and portals, stored in positions.yml and kept parsed in memory. */
public final class AreaStore {

    private record BlockKey(String world, int x, int y, int z) {
    }

    private final File file;
    private final Logger logger;
    private YamlConfiguration yaml = new YamlConfiguration();
    private List<Area> areas = List.of();
    private Map<String, Portal> portals = Map.of();
    private Map<BlockKey, Portal> portalsByBlock = Map.of();

    public AreaStore(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public void reload() {
        yaml = YamlConfiguration.loadConfiguration(file);

        List<Area> loadedAreas = new ArrayList<>();
        ConfigurationSection areaSection = yaml.getConfigurationSection("areas");
        if (areaSection != null) {
            for (String name : areaSection.getKeys(false)) {
                try {
                    Loc pos1 = Loc.parse(areaSection.getString(name + ".pos1"));
                    Loc pos2 = Loc.parse(areaSection.getString(name + ".pos2"));
                    if (pos1 == null || pos2 == null) {
                        logger.warning("Area '" + name + "' has no pos1/pos2, skipping it.");
                        continue;
                    }
                    Difficulty difficulty = Difficulty.parse(areaSection.getString(name + ".difficulty"));
                    if (difficulty == null) {
                        logger.warning("Area '" + name + "' has no valid difficulty, using BALANCED.");
                        difficulty = Difficulty.BALANCED;
                    }
                    loadedAreas.add(new Area(name, pos1, pos2, Loc.parse(areaSection.getString(name + ".fallpos")),
                            difficulty, areaSection.getInt(name + ".max", -1)));
                } catch (IllegalArgumentException e) {
                    logger.warning("Could not load area '" + name + "': " + e.getMessage());
                }
            }
        }

        Map<String, Portal> loadedPortals = new LinkedHashMap<>();
        Map<BlockKey, Portal> byBlock = new HashMap<>();
        ConfigurationSection portalSection = yaml.getConfigurationSection("portals");
        if (portalSection != null) {
            for (String name : portalSection.getKeys(false)) {
                try {
                    Loc loc = Loc.parse(portalSection.getString(name + ".loc"));
                    if (loc == null) continue;
                    Portal portal = new Portal(name, loc, portalSection.getString(name + ".area"));
                    loadedPortals.put(name, portal);
                    byBlock.put(new BlockKey(loc.world(), loc.blockX(), loc.blockY(), loc.blockZ()), portal);
                } catch (IllegalArgumentException e) {
                    logger.warning("Could not load portal '" + name + "': " + e.getMessage());
                }
            }
        }

        areas = List.copyOf(loadedAreas);
        portals = loadedPortals;
        portalsByBlock = byBlock;
    }

    public List<Area> areas() {
        return areas;
    }

    public Area area(String name) {
        for (Area area : areas) {
            if (area.name().equalsIgnoreCase(name)) return area;
        }
        return null;
    }

    public Collection<Portal> portals() {
        return portals.values();
    }

    public Portal portal(String name) {
        return portals.get(name);
    }

    public Portal portalAt(String world, int x, int y, int z) {
        return portalsByBlock.isEmpty() ? null : portalsByBlock.get(new BlockKey(world, x, y, z));
    }

    public void saveArea(Area area) {
        String path = "areas." + area.name();
        yaml.set(path, null);
        yaml.set(path + ".pos1", area.pos1().format());
        yaml.set(path + ".pos2", area.pos2().format());
        if (area.fallPos() != null) yaml.set(path + ".fallpos", area.fallPos().format());
        yaml.set(path + ".difficulty", area.difficulty().name());
        yaml.set(path + ".max", area.rawMaxPlayers());
        write();
    }

    public boolean removeArea(String name) {
        Area area = area(name);
        if (area == null) return false;
        yaml.set("areas." + area.name(), null);
        write();
        return true;
    }

    public void savePortal(Portal portal) {
        String path = "portals." + portal.name();
        yaml.set(path, null);
        yaml.set(path + ".loc", portal.loc().format());
        if (portal.area() != null) yaml.set(path + ".area", portal.area());
        write();
    }

    public boolean removePortal(String name) {
        if (!portals.containsKey(name)) return false;
        yaml.set("portals." + name, null);
        write();
        return true;
    }

    private void write() {
        yaml.options().setHeader(List.of(
                "Arény a portály. Upravuj raději příkazy /ajpk setup a /ajpk portals.",
                "Formát pozice: svět,x,y,z,yaw,pitch"));
        try {
            yaml.save(file);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Could not save " + file.getName(), e);
        }
        reload();
    }
}
