package us.ajg0702.parkour.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import us.ajg0702.parkour.game.Session;

/** Called when a player has started parkour and stands on the first block. */
public class PlayerStartParkourEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Session session;

    public PlayerStartParkourEvent(Session session) {
        this.session = session;
    }

    public Session getSession() {
        return session;
    }

    public Player getPlayer() {
        return session.getPlayer();
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
