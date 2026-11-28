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
 * Jumps only go along the four axes. A candidate is usable when it lies inside the area
 * and the column around it is free; among usable candidates the best-scored one wins,
 * with ties broken at random. The scoring keeps the feel of ajParkour 2.x: straight ahead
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
    private static final int[][] AXES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private JumpGenerator() {
    }

    /**
     * @param from   block the jump starts on
     * @param lastDy height change of the previous jump (0 if there was none); after a step up
     *               the next block stays level
     * @param yaw    the player's yaw in degrees
     * @param others block positions of every other player in the same area
     * @return the next block, or empty if there is no free spot in any direction
     */
    public static Optional<Pos> next(Pos from, int lastDy, Range range, float yaw, Bounds bounds,
                                     BlockView view, List<List<Pos>> others, Random rnd) {
        int rolled = between(rnd, range.min(), range.max());
        Optional<Pos> pick = pick(from, lastDy, rolled, yaw, bounds, view, others, rnd);
        // Cornered or obstructed: fall back to any other length, longest first.
        for (int length = Math.min(range.max(), MAX_LENGTH); pick.isEmpty() && length >= 2; length--) {
            if (length != rolled) {
                pick = pick(from, lastDy, length, yaw, bounds, view, others, rnd);
            }
        }
        return pick;
    }

    private static Optional<Pos> pick(Pos from, int lastDy, int length, float yaw, Bounds bounds,
                                      BlockView view, List<List<Pos>> others, Random rnd) {
        int maxDy = 1;
        if (length >= MAX_LENGTH) {
            length = MAX_LENGTH;
            maxDy = 0;
        }
        if (lastDy > 0) {
            maxDy = 0;
        }

        Set<Pos> candidates = new LinkedHashSet<>();
        for (int[] axis : AXES) {
            for (int dy = -maxDy; dy <= maxDy; dy++) {
                candidates.add(new Pos(from.x + axis[0] * length, from.y + dy, from.z + axis[1] * length));
            }
        }

        int facing = facing(yaw);
        int best = Integer.MIN_VALUE;
        List<Pos> bestPositions = new ArrayList<>();
        for (Pos candidate : candidates) {
            if (!bounds.contains(candidate) || !isFree(candidate, view)) continue;
            int score = score(candidate, from, facing, bounds, others, rnd);
            if (score > best) {
                best = score;
                bestPositions.clear();
            }
            if (score == best) {
                bestPositions.add(candidate);
            }
        }
        if (bestPositions.isEmpty()) return Optional.empty();
        return Optional.of(bestPositions.get(rnd.nextInt(bestPositions.size())));
    }

    /** The block itself, two below it and three above it must be air. */
    static boolean isFree(Pos p, BlockView view) {
        for (int dy = -2; dy <= 3; dy++) {
            if (!view.isAir(p.x, p.y + dy, p.z)) return false;
        }
        return true;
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
