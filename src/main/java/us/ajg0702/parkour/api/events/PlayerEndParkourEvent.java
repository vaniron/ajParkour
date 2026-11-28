package us.ajg0702.parkour.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Called when a player's game ends: they fell, were removed, left, or the server is stopping. */
public class PlayerEndParkourEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final int fallScore;

    public PlayerEndParkourEvent(Player player, int fallScore) {
        this.player = player;
        this.fallScore = fallScore;
    }

    public Player getPlayer() {
        return player;
    }

    /** The score the player finished with. */
    public int getFallScore() {
        return fallScore;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
