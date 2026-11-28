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

    /** The production area on the lobby: 66 x 35 x 75 blocks. */
    private static final Bounds AREA = Bounds.of(-121, 150, -52, -56, 116, 22);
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
                Optional<Pos> next = JumpGenerator.next(from, lastDy, range, rnd.nextFloat() * 360 - 180, AREA, view, List.of(), List.of(), rnd);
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
            Pos to = JumpGenerator.next(from, 0, new Range(2, 2), -90, AREA, wall, List.of(), List.of(), new Random(seed)).orElseThrow();
            assertNotEquals(from.x() + 2, to.x());
        }
    }

    @Test
    void headroomAboveTheBlockMustBeFree() {
        Pos from = new Pos(-70, 130, -10);
        // ceiling four blocks above the level candidates, over every spot two blocks away
        BlockView ceiling = (x, y, z) -> y != from.y() + 4 || horizontal(from, new Pos(x, from.y(), z)) != 2;
        for (long seed = 0; seed < 100; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(2, 2), 0, AREA, ceiling, List.of(), List.of(), new Random(seed)).orElseThrow();
            assertEquals(from.y() - 1, to.y(), "only the lower candidates have four free blocks above");
        }
    }

    @Test
    void neverJumpsThroughABlock() {
        Pos from = new Pos(-70, 130, -10);
        // a block at head height one step towards +z: every jump that way would run into it
        Pos obstacle = new Pos(-70, 132, -9);
        BlockView view = (x, y, z) -> !obstacle.equals(new Pos(x, y, z));
        for (long seed = 0; seed < 300; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(2, 5), 0, AREA, view, List.of(), List.of(), new Random(seed)).orElseThrow();
            assertFalse(to.z() > from.z(), "jumped through the obstacle to " + to);
        }
    }

    @Test
    void staysOutOfTheAirAnotherPlayerJumpsThrough() {
        Pos from = new Pos(-70, 130, -10);
        // their jump runs along x, three blocks in front of us
        List<Pos> theirs = List.of(new Pos(-72, 130, -7), new Pos(-68, 130, -7));
        BlockView view = (x, y, z) -> !theirs.contains(new Pos(x, y, z));
        int underTheirJump = 0;
        for (long seed = 0; seed < 2000; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, view, List.of(), List.of(theirs), new Random(seed)).orElseThrow();
            assertNotEquals(new Pos(-70, 131, -7), to, "block placed where they fly");
            if (to.x() == -70 && to.z() == -7) underTheirJump++;
        }
        assertTrue(underTheirJump > 0, "a block level with theirs or lower is harmless and stays allowed");
    }

    @Test
    void doesNotHangLowOverAnotherPlayersBlock() {
        Pos from = new Pos(-70, 130, -10);
        // their block is low enough for the spots three and four above it to pass the column check
        Pos theirs = new Pos(-70, 127, -7);
        BlockView view = (x, y, z) -> !theirs.equals(new Pos(x, y, z));
        for (long seed = 0; seed < 500; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, view, List.of(), List.of(List.of(theirs)), new Random(seed)).orElseThrow();
            assertFalse(to.x() == theirs.x() && to.z() == theirs.z(), "ceiling over their block at " + to);
        }
    }

    @Test
    void doesNotBlockItsOwnEarlierJump() {
        // our course ran four blocks towards +z; the newest block is the one we generate from
        List<Pos> own = List.of(new Pos(-70, 130, -14), new Pos(-70, 130, -10));
        Pos from = own.get(1);
        BlockView view = (x, y, z) -> !own.contains(new Pos(x, y, z));
        int backAndLevel = 0;
        for (long seed = 0; seed < 3000; seed++) {
            // looking back the way we came, so that turning back is the favoured direction
            Pos to = JumpGenerator.next(from, 0, new Range(2, 2), 180, AREA, view, own, List.of(), new Random(seed)).orElseThrow();
            assertNotEquals(new Pos(-70, 131, -12), to, "block placed in the middle of our own jump");
            if (to.equals(new Pos(-70, 130, -12)) || to.equals(new Pos(-70, 129, -12))) backAndLevel++;
        }
        assertTrue(backAndLevel > 0, "a block level with the course or lower stays allowed");
    }

    @Test
    void fallsBackToAnotherLengthWhenTheRolledOneIsBlocked() {
        Pos from = new Pos(-70, 130, -10);
        // nothing may be placed exactly 4 blocks away
        BlockView view = (x, y, z) -> horizontal(from, new Pos(x, from.y(), z)) != 4;
        for (long seed = 0; seed < 50; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(4, 4), 0, AREA, view, List.of(), List.of(), new Random(seed)).orElseThrow();
            assertNotEquals(4, horizontal(from, to));
        }
    }

    @Test
    void takesALongerJumpRatherThanGivingUp() {
        Pos from = new Pos(-70, 130, -10);
        // something under every spot two blocks away, so no block fits there at any height
        BlockView view = (x, y, z) -> y != from.y() - 1 || horizontal(from, new Pos(x, from.y(), z)) != 2;
        for (long seed = 0; seed < 50; seed++) {
            Pos to = JumpGenerator.next(from, 0, new Range(2, 2), 0, AREA, view, List.of(), List.of(), new Random(seed)).orElseThrow();
            assertEquals(3, horizontal(from, to), "the shortest length that still fits");
        }
    }

    @Test
    void placesAnAwkwardBlockRatherThanEndingTheGame() {
        // Seen in simulation: we stand one block from the +z wall, our previous block is behind us,
        // and another player's course runs along the wall right over our head. No direction has
        // a clear flight path, but the game must go on.
        List<Pos> own = List.of(new Pos(-83, 132, 19), new Pos(-83, 131, 21));
        List<Pos> theirs = List.of(new Pos(-86, 133, 21), new Pos(-84, 134, 21), new Pos(-82, 134, 21));
        BlockView view = (x, y, z) -> !own.contains(new Pos(x, y, z)) && !theirs.contains(new Pos(x, y, z));
        for (long seed = 0; seed < 50; seed++) {
            Pos to = JumpGenerator.next(own.get(1), -1, new Range(2, 2), 0, AREA, view, own, List.of(theirs), new Random(seed)).orElseThrow();
            assertTrue(AREA.contains(to));
            assertEquals(21, to.z(), "the only free spots are along the wall");
        }
    }

    @Test
    void givesUpWhenThereIsNoRoomAtAll() {
        Pos from = new Pos(-70, 130, -10);
        assertTrue(JumpGenerator.next(from, 0, new Range(2, 5), 0, AREA, (x, y, z) -> false, List.of(), List.of(), new Random(1)).isEmpty());
    }

    @Test
    void staysInsideATightArea() {
        Bounds small = Bounds.of(0, 100, 0, 6, 104, 6);
        Random rnd = new Random(7);
        Pos from = new Pos(3, 102, 3);
        for (int i = 0; i < 200; i++) {
            Optional<Pos> next = JumpGenerator.next(from, 0, new Range(2, 5), rnd.nextFloat() * 360, small, EMPTY, List.of(), List.of(), rnd);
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
            Pos withOther = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, view, List.of(), List.of(List.of(theirs)), new Random(seed)).orElseThrow();
            Pos withoutOther = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, EMPTY, List.of(), List.of(), new Random(seed)).orElseThrow();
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
            Pos to = JumpGenerator.next(from, 0, new Range(3, 3), 0, AREA, EMPTY, List.of(), List.of(), new Random(seed)).orElseThrow();
            if (to.z() > from.z()) ahead++;
            else if (to.z() < from.z()) back++;
            else sideways++;
        }
        assertEquals(0, back, "a free side or forward spot always beats going back");
        assertTrue(ahead > 300 && sideways > 300, "ahead=" + ahead + " sideways=" + sideways);
    }
}
