package us.ajg0702.parkour.game;

import org.junit.jupiter.api.Test;
import us.ajg0702.parkour.game.JumpGenerator.BlockView;
import us.ajg0702.parkour.game.JumpGenerator.Bounds;
import us.ajg0702.parkour.game.JumpGenerator.Pos;
import us.ajg0702.parkour.game.JumpGenerator.Range;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JumpGeneratorTest {

    /** The production area on the lobby: 33 x 35 x 75 blocks. */
    private static final Bounds AREA = Bounds.of(-88, 150, -52, -56, 116, 22);
    private static final BlockView EMPTY = (x, y, z) -> true;

    private static int horizontal(Pos a, Pos b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z());
    }

    /** Plays long courses the way the game does and checks every jump. */
    @Test
    void everyJumpIsInsideTheAreaAxisAlignedAndWithinRange() {
        Range range = new Range(2, 5);
        for (long seed = 0; seed < 50; seed++) {
            Random rnd = new Random(seed);
            Set<Pos> placed = new HashSet<>();
            BlockView view = (x, y, z) -> !placed.contains(new Pos(x, y, z));
            List<Pos> course = new ArrayList<>();

            Pos from = AREA.randomPos(rnd);
            int lastDy = 0;
            for (int i = 0; i < 300; i++) {
                Optional<Pos> next = JumpGenerator.next(from, lastDy, range, rnd.nextFloat() * 360 - 180, AREA, view, List.of(), rnd);
                if (next.isEmpty()) break;
                Pos to = next.get();

                assertTrue(AREA.contains(to), "outside the area: " + to);
                assertTrue(to.x() == from.x() || to.z() == from.z(), "diagonal jump " + from + " -> " + to);
                int length = horizontal(from, to);
                assertTrue(length >= 2 && length <= 5, "length " + length);
                int dy = to.y() - from.y();
                assertTrue(Math.abs(dy) <= 1, "height change " + dy);
                if (length == 5) assertEquals(0, dy, "longest jump must stay level");
                if (lastDy > 0) assertEquals(0, dy, "no height change right after a step up");
                assertFalse(placed.contains(to), "block placed twice");

                placed.add(to);
                course.add(to);
                // the game keeps three blocks: drop the oldest
                if (course.size() > 3) placed.remove(course.remove(0));
                lastDy = i == 0 ? 0 : dy;
                from = to;
            }
            assertTrue(course.size() >= 3, "course ended early for seed " + seed);
        }
    }

    @Test
    void neverPicksAnObstructedSpot() {
        // a wall right in front (+x) of the start, at every height
        Pos from = new Pos(-70, 130, -10);
        BlockView wall = (x, y, z) -> x != from.x() + 2;
        for (long seed = 0; seed < 200; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(2, 2), -90, AREA, wall, List.of(), new Random(seed)).orElseThrow();
            assertNotEquals(from.x() + 2, to.x());
        }
    }

    @Test
    void headroomAboveTheBlockMustBeFree() {
        Pos from = new Pos(-70, 130, -10);
        // ceiling three blocks above the level candidates, everywhere
        BlockView ceiling = (x, y, z) -> y != from.y() + 3;
        for (long seed = 0; seed < 100; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(2, 2), 0, AREA, ceiling, List.of(), new Random(seed)).orElseThrow();
            assertEquals(from.y() - 1, to.y(), "only the lower candidates have three free blocks above");
        }
    }

    @Test
    void fallsBackToAnotherLengthWhenTheRolledOneIsBlocked() {
        Pos from = new Pos(-70, 130, -10);
        // nothing may be placed exactly 4 blocks away
        BlockView view = (x, y, z) -> horizontal(from, new Pos(x, from.y(), z)) != 4;
        for (long seed = 0; seed < 50; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(4, 4), 0, AREA, view, List.of(), new Random(seed)).orElseThrow();
            assertNotEquals(4, horizontal(from, to));
        }
    }

    @Test
    void givesUpWhenThereIsNoRoomAtAll() {
        Pos from = new Pos(-70, 130, -10);
        assertTrue(JumpGenerator.next(from, 0, new Range(2, 5), 0, AREA, (x, y, z) -> false, List.of(), new Random(1)).isEmpty());
    }

    @Test
    void staysInsideATightArea() {
        Bounds small = Bounds.of(0, 100, 0, 6, 104, 6);
        Random rnd = new Random(7);
        Pos from = new Pos(3, 102, 3);
        for (int i = 0; i < 200; i++) {
            Optional<Pos> next = JumpGenerator.next(from, 0, new Range(2, 5), rnd.nextFloat() * 360, small, EMPTY, List.of(), rnd);
            assertTrue(next.isPresent());
            assertTrue(small.contains(next.get()));
            from = next.get();
        }
    }

    @Test
    void otherPlayersCoursesPushTheJumpAway() {
        Pos from = new Pos(-70, 130, -10);
        // another player's block sits where the +z jump would land; the block itself is not air
        Pos theirs = new Pos(-70, 130, -7);
        BlockView view = (x, y, z) -> !theirs.equals(new Pos(x, y, z));
        int crowded = 0, alone = 0;
        for (long seed = 0; seed < 2000; seed++) {
            // looking towards +z, straight at the other course
            Pos withOther = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, view, List.of(List.of(theirs)), new Random(seed)).orElseThrow();
            Pos withoutOther = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, EMPTY, List.of(), new Random(seed)).orElseThrow();
            assertNotEquals(theirs, withOther);
            if (withOther.z() > from.z()) crowded++;
            if (withoutOther.z() > from.z()) alone++;
        }
        assertTrue(crowded * 2 < alone, "towards the other course: " + crowded + ", with nobody there: " + alone);
    }

    @Test
    void facingFollowsMinecraftYaw() {
        assertEquals(2, JumpGenerator.facing(0));      // +z
        assertEquals(1, JumpGenerator.facing(90));     // -x
        assertEquals(3, JumpGenerator.facing(180));    // -z
        assertEquals(3, JumpGenerator.facing(-180));
        assertEquals(0, JumpGenerator.facing(-90));    // +x
        assertEquals(0, JumpGenerator.facing(270));
        assertEquals(2, JumpGenerator.facing(725));    // wraps around
    }

    @Test
    void turningBackIsRare() {
        Pos from = new Pos(-70, 130, -10);
        int ahead = 0, sideways = 0, back = 0;
        for (long seed = 0; seed < 3000; seed++) {
            // looking towards +z
            Pos to = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, EMPTY, List.of(), new Random(seed)).orElseThrow();
            if (to.z() > from.z()) ahead++;
            else if (to.z() < from.z()) back++;
            else sideways++;
        }
        assertEquals(0, back, "a free side or forward spot always beats going back");
        assertTrue(ahead > 300 && sideways > 300, "ahead=" + ahead + " sideways=" + sideways);
    }
}
