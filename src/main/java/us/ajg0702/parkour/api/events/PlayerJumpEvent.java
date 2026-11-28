package us.ajg0702.parkour.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import us.ajg0702.parkour.game.Session;

/** Called each time a player reaches the next block. */
public class PlayerJumpEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Session session;

    public PlayerJumpEvent(Session session) {
        this.session = session;
    }

    public Session getSession() {
        return session;
    }

    public Player getPlayer() {
        return session.getPlayer();
    }

    /** The player's score after this jump. */
    public int getCurrentScore() {
        return session.getScore();
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
