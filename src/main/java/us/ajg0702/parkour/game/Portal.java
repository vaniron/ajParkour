package us.ajg0702.parkour.game;

/**
 * A block that starts parkour when walked into.
 *
 * @param area name of the area to start in, or null to pick the least crowded one
 */
public record Portal(String name, Loc loc, String area) {
}
