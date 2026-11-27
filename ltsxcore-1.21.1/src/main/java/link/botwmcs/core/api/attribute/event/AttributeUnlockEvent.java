package link.botwmcs.core.api.attribute.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * Fired on the NeoForge main bus when an attribute transitions from locked to unlocked.
 * Server side, main thread; listeners must not re-enter the attribute API for the same id.
 */
public class AttributeUnlockEvent extends Event {
    private final ServerPlayer player;
    private final ResourceLocation attributeId;

    public AttributeUnlockEvent(ServerPlayer player, ResourceLocation attributeId) {
        this.player = java.util.Objects.requireNonNull(player, "player");
        this.attributeId = java.util.Objects.requireNonNull(attributeId, "attributeId");
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public ResourceLocation getAttributeId() {
        return attributeId;
    }
}
