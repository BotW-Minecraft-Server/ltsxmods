package link.botwmcs.core.api.attribute.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * Fired on the NeoForge main bus after an attribute value changed. Server side, main thread;
 * listeners must not re-enter the attribute API for the same id.
 */
public class AttributeValueChangedEvent extends Event {
    public enum Cause {
        CONSUME, RESTORE, REGEN, SET, DEATH_RESET, CLAMP
    }

    private final ServerPlayer player;
    private final ResourceLocation attributeId;
    private final double oldValue;
    private final double newValue;
    private final Cause cause;

    public AttributeValueChangedEvent(ServerPlayer player, ResourceLocation attributeId,
            double oldValue, double newValue, Cause cause) {
        this.player = java.util.Objects.requireNonNull(player, "player");
        this.attributeId = java.util.Objects.requireNonNull(attributeId, "attributeId");
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.cause = java.util.Objects.requireNonNull(cause, "cause");
    }

    public ServerPlayer player() {
        return player;
    }

    public ResourceLocation attributeId() {
        return attributeId;
    }

    public double oldValue() {
        return oldValue;
    }

    public double newValue() {
        return newValue;
    }

    public Cause cause() {
        return cause;
    }
}
