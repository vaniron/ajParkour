package us.ajg0702.parkour.game;

import java.util.Locale;

/** Difficulty of an area. BALANCED starts easy and gets harder as the score grows. */
public enum Difficulty {
    EASY, MEDIUM, HARD, EXPERT, BALANCED;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Difficulty parse(String raw) {
        if (raw == null) return null;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
