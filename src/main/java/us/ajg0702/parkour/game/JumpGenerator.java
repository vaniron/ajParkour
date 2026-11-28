package us.ajg0702.parkour.game;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Picks where the next parkour block goes. Pure logic with no server classes, so the
 * rules can be unit tested.
 *
 * Jumps only go along the four axes. A candidate is usable when it lies inside the area,
 * the column around it is free, nothing stands in the air on the way to it, and it would
 * not get in the way of a jump that is already laid out, the player's own or anyone
 * else's. Among usable candidates the best-scored
 * one wins, with ties broken at random. The scoring keeps the feel of ajParkour 2.x: straight ahead
 * is a gamble (often worse than turning), going backwards is rarely chosen, and blocks
 * are pushed away from the area walls and from other players' courses.
 */
public final class JumpGenerator {

    public record Pos(int x, int y, int z) {
        public double distance(Pos o) {
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /** Inclusive block bounds of an area. */
    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        public static Bounds of(int x1, int y1, int z1, int x2, int y2, int z2) {
            return new Bounds(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                    Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
        }

        public boolean contains(Pos p) {
            return p.x >= minX && p.x <= maxX && p.y >= minY && p.y <= maxY && p.z >= minZ && p.z <= maxZ;
        }

        /** Distance in blocks from a position inside the area to the nearest face. */
        public int distanceFromWall(Pos p) {
            int d = Math.min(maxX - p.x, p.x - minX);
            d = Math.min(d, Math.min(maxY - p.y, p.y - minY));
            return Math.min(d, Math.min(maxZ - p.z, p.z - minZ));
        }

        public Pos randomPos(Random rnd) {
            return new Pos(between(rnd, minX, maxX), between(rnd, minY, maxY), between(rnd, minZ, maxZ));
        }
    }

    /** Jump length range of a difficulty; 2 means one block of gap. */
    public record Range(int min, int max) {
    }

    @FunctionalInterface
    public interface BlockView {
        boolean isAir(int x, int y, int z);
    }

    /** Longest jump that can still be made; at this length the block never goes up or down. */
    private static final int MAX_LENGTH = 5;
    /** Blocks of air above a block that a full jump from it passes through; anything lower cuts the jump short. */
    private static final int HEADROOM = 4;
    private static final int[][] AXES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private JumpGenerator() {
    }

    /** Everything a pick depends on apart from the jump length. */
    private record Jump(Pos from, int lastDy, float yaw, Bounds bounds, BlockView view,
                        List<Pos> own, List<List<Pos>> others, Random rnd) {
    }

    /**
     * @param from   block the jump starts on
     * @param lastDy height change of the previous jump (0 if there was none); after a step up
     *               the next block stays level
     * @param yaw    the player's yaw in degrees
     * @param own    the player's blocks that are still in the world, oldest first
     * @param others block positions of every other player in the same area
     * @return the next block, or empty if there is no free spot in any direction
     */
    public static Optional<Pos> next(Pos from, int lastDy, Range range, float yaw, Bounds bounds,
                                     BlockView view, List<Pos> own, List<List<Pos>> others, Random rnd) {
        Jump jump = new Jump(from, lastDy, yaw, bounds, view, own, others, rnd);
        Optional<Pos> pick = anyLength(jump, range, true);
        // Boxed in by courses that cross here. Their blocks are gone within seconds, so a jump
        // that is awkward for a moment beats ending the game.
        if (pick.isEmpty()) {
            pick = anyLength(jump, range, false);
        }
        return pick;
    }

    private static Optional<Pos> anyLength(Jump jump, Range range, boolean keepClear) {
        int rolled = between(jump.rnd, range.min(), range.max());
        Optional<Pos> pick = pick(jump, rolled, keepClear);
        // Cornered or obstructed: fall back to any other length the difficulty allows, longest first.
        for (int length = Math.min(range.max(), MAX_LENGTH); pick.isEmpty() && length >= 2; length--) {
            if (length != rolled) {
                pick = pick(jump, length, keepClear);
            }
        }
        // Still nothing: a jump a little longer than the difficulty asks for beats ending the game.
        for (int length = range.max() + 1; pick.isEmpty() && length <= MAX_LENGTH; length++) {
            pick = pick(jump, length, keepClear);
        }
        return pick;
    }

    /**
     * @param keepClear also require a free flight path and keep out of the way of laid-out jumps;
     *                  without it only the area and the column around the block are checked
     */
    private static Optional<Pos> pick(Jump jump, int length, boolean keepClear) {
        Pos from = jump.from;
        int maxDy = 1;
        if (length >= MAX_LENGTH) {
            length = MAX_LENGTH;
            maxDy = 0;
        }
        if (jump.lastDy > 0) {
            maxDy = 0;
        }

        Set<Pos> candidates = new LinkedHashSet<>();
        for (int[] axis : AXES) {
            for (int dy = -maxDy; dy <= maxDy; dy++) {
                candidates.add(new Pos(from.x + axis[0] * length, from.y + dy, from.z + axis[1] * length));
            }
        }

        int facing = facing(jump.yaw);
        int best = Integer.MIN_VALUE;
        List<Pos> bestPositions = new ArrayList<>();
        for (Pos candidate : candidates) {
            if (!jump.bounds.contains(candidate) || !isFree(candidate, jump.view)) continue;
            if (keepClear && !keepsClear(candidate, jump)) continue;
            int score = score(candidate, from, facing, jump.bounds, jump.others, jump.rnd);
            if (score > best) {
                best = score;
                bestPositions.clear();
            }
            if (score == best) {
                bestPositions.add(candidate);
            }
        }
        if (bestPositions.isEmpty()) return Optional.empty();
        return Optional.of(bestPositions.get(jump.rnd.nextInt(bestPositions.size())));
    }

    private static boolean keepsClear(Pos candidate, Jump jump) {
        if (!isPathClear(jump.from, candidate, jump.view) || isInTheWay(candidate, jump.own)) return false;
        for (List<Pos> course : jump.others) {
            if (isInTheWay(candidate, course)) return false;
        }
        return true;
    }

    /** The block itself, two below it and the headroom above it must be air. */
    static boolean isFree(Pos p, BlockView view) {
        for (int dy = -2; dy <= HEADROOM; dy++) {
            if (!view.isAir(p.x, p.y + dy, p.z)) return false;
        }
        return true;
    }

    /** The air a player flies through between the two blocks must be free. */
    static boolean isPathClear(Pos from, Pos to, BlockView view) {
        int stepX = Integer.signum(to.x - from.x);
        int stepZ = Integer.signum(to.z - from.z);
        int lowest = Math.min(from.y, to.y) + 1;
        int highest = Math.max(from.y, to.y) + HEADROOM;
        for (int x = from.x + stepX, z = from.z + stepZ; x != to.x || z != to.z; x += stepX, z += stepZ) {
            for (int y = lowest; y <= highest; y++) {
                if (!view.isAir(x, y, z)) return false;
            }
        }
        return true;
    }

    /**
     * Would a block here spoil a course? It would if it hung low over one of the course's
     * blocks, or stood in the air between two consecutive ones.
     */
    static boolean isInTheWay(Pos candidate, List<Pos> course) {
        for (int i = 0; i < course.size(); i++) {
            Pos block = course.get(i);
            int above = candidate.y - block.y;
            if (candidate.x == block.x && candidate.z == block.z && above > 0 && above <= HEADROOM) return true;
            if (i > 0 && isBetween(course.get(i - 1), block, candidate)) return true;
        }
        return false;
    }

    /** Is {@code p} in the air a player flies through when jumping from {@code a} to {@code b}? */
    private static boolean isBetween(Pos a, Pos b, Pos p) {
        if (p.y < Math.min(a.y, b.y) + 1 || p.y > Math.max(a.y, b.y) + HEADROOM) return false;
        if (a.x == b.x) return p.x == a.x && p.z > Math.min(a.z, b.z) && p.z < Math.max(a.z, b.z);
        if (a.z == b.z) return p.z == a.z && p.x > Math.min(a.x, b.x) && p.x < Math.max(a.x, b.x);
        return false;
    }

    /** Axis the player looks along, as an index into {@link #AXES}. */
    static int facing(float yaw) {
        float normalized = ((yaw % 360) + 360) % 360; // 0 = +z, 90 = -x, 180 = -z, 270 = +x
        if (normalized >= 315 || normalized <= 45) return 2;
        if (normalized < 135) return 1;
        if (normalized <= 225) return 3;
        return 0;
    }

    static int score(Pos candidate, Pos from, int facing, Bounds bounds, List<List<Pos>> others, Random rnd) {
        int score = 10;

        int direction = direction(candidate, from);
        if (direction == facing) {
            score += between(rnd, -10, 1);
        } else if (isOpposite(direction, facing)) {
            score -= 7;
        } else {
            score -= 3;
        }

        double nearestOther = Double.MAX_VALUE;
        for (List<Pos> course : others) {
            for (Pos block : course) {
                nearestOther = Math.min(nearestOther, candidate.distance(block));
            }
        }
        if (nearestOther != Double.MAX_VALUE) {
            long crowding = 7 - Math.round(nearestOther);
            if (crowding > 0) score -= (int) crowding;
        }

        int wall = bounds.distanceFromWall(candidate);
        if (wall <= 0) {
            score -= 10;
        } else if (wall < 7) {
            score -= 7 - wall;
        }
        return score;
    }

    private static int direction(Pos candidate, Pos from) {
        if (candidate.x > from.x) return 0;
        if (candidate.x < from.x) return 1;
        return candidate.z > from.z ? 2 : 3;
    }

    private static boolean isOpposite(int a, int b) {
        return a != b && a / 2 == b / 2;
    }

    private static int between(Random rnd, int min, int max) {
        return min >= max ? min : min + rnd.nextInt(max - min + 1);
    }
}
