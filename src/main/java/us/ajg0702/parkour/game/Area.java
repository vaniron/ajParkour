package us.ajg0702.parkour.game;

import us.ajg0702.parkour.game.JumpGenerator.Bounds;

/** A box of air in which courses are generated. */
public final class Area {

    private final String name;
    private final Loc pos1;
    private final Loc pos2;
    private final Loc fallPos;
    private final Difficulty difficulty;
    private final int maxPlayers;
    private final Bounds bounds;

    /**
     * @param fallPos    where players are sent after falling, or null to leave them where they are
     * @param maxPlayers player limit, negative for unlimited
     */
    public Area(String name, Loc pos1, Loc pos2, Loc fallPos, Difficulty difficulty, int maxPlayers) {
        this.name = name;
        this.pos1 = pos1;
        this.pos2 = pos2;
        this.fallPos = fallPos;
        this.difficulty = difficulty;
        this.maxPlayers = maxPlayers;
        this.bounds = Bounds.of(pos1.blockX(), pos1.blockY(), pos1.blockZ(),
                pos2.blockX(), pos2.blockY(), pos2.blockZ());
    }

    public String name() {
        return name;
    }

    public String world() {
        return pos1.world();
    }

    public Loc pos1() {
        return pos1;
    }

    public Loc pos2() {
        return pos2;
    }

    public Loc fallPos() {
        return fallPos;
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    public int maxPlayers() {
        return maxPlayers < 0 ? Integer.MAX_VALUE : maxPlayers;
    }

    /** The stored limit, negative when unlimited. */
    public int rawMaxPlayers() {
        return maxPlayers;
    }

    public Bounds bounds() {
        return bounds;
    }
}
