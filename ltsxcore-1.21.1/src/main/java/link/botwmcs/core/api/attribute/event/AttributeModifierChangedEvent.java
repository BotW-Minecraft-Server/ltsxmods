package link.botwmcs.core.api.attribute.event;

import link.botwmcs.core.api.attribute.AttributeModifier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * Fired on the NeoForge main bus when a modifier was added, replaced by the same source id or removed.
 * Server side, main thread; listeners must not re-enter the attribute API for the same id.
 */
public class AttributeModifierChangedEvent extends Event {
    public enum Kind {
        ADDED, REPLACED, REMOVED
    }

    private final ServerPlayer player;
    private final ResourceLocation attributeId;
    private final AttributeModifier modifier;
    private final Kind kind;

    public AttributeModifierChangedEvent(ServerPlayer player, ResourceLocation attributeId,
            AttributeModifier modifier, Kind kind) {
        this.player = java.util.Objects.requireNonNull(player, "player");
        this.attributeId = java.util.Objects.requireNonNull(attributeId, "attributeId");
        this.modifier = java.util.Objects.requireNonNull(modifier, "modifier");
        this.kind = java.util.Objects.requireNonNull(kind, "kind");
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public ResourceLocation getAttributeId() {
        return attributeId;
    }

    public AttributeModifier getModifier() {
        return modifier;
    }

    public Kind getKind() {
        return kind;
    }
}
