package us.ajg0702.parkour.game;

import org.bukkit.configuration.ConfigurationSection;
import us.ajg0702.parkour.game.JumpGenerator.Range;

import java.util.EnumMap;
import java.util.Map;

/** Jump lengths per difficulty, read from jumps.yml. */
public final class JumpSettings {

    private final Map<Difficulty, Range> ranges = new EnumMap<>(Difficulty.class);
    private final int mediumFrom;
    private final int hardFrom;
    private final int expertFrom;

    public JumpSettings(ConfigurationSection config) {
        for (Difficulty d : Difficulty.values()) {
            if (d == Difficulty.BALANCED) continue;
            int min = Math.max(1, config.getInt(d.key() + "-min", 2));
            int max = Math.max(min, config.getInt(d.key() + "-max", min));
            ranges.put(d, new Range(min, max));
        }
        mediumFrom = config.getInt("balanced-start-medium", 10);
        hardFrom = config.getInt("balanced-start-hard", 30);
        expertFrom = config.getInt("balanced-start-expert", 70);
    }

    public Range range(Difficulty difficulty) {
        return ranges.get(difficulty);
    }

    /** Jump range for an area's difficulty at the player's current score. */
    public Range range(Difficulty areaDifficulty, int score) {
        if (areaDifficulty != Difficulty.BALANCED) return ranges.get(areaDifficulty);
        if (score >= expertFrom) return ranges.get(Difficulty.EXPERT);
        if (score >= hardFrom) return ranges.get(Difficulty.HARD);
        if (score >= mediumFrom) return ranges.get(Difficulty.MEDIUM);
        return ranges.get(Difficulty.EASY);
    }
}
