package link.botwmcs.core.service.attribute.vanilla;

import java.util.List;
import link.botwmcs.core.api.attribute.AttributeModifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * Routes one minecraft-namespace attribute id onto vanilla state. Server thread only; amounts are
 * doubles, and integer-bound values round consumption up and restoration down.
 */
public interface VanillaBinding {
    boolean isUnlocked(ServerPlayer player);

    double getCurrent(ServerPlayer player);

    double getMax(ServerPlayer player);

    /** Restores up to max and returns the amount actually applied. */
    double restore(ServerPlayer player, double amount);

    /** Returns false when the current value is below the requested amount; no side effects then. */
    boolean tryConsume(ServerPlayer player, double amount);

    void setCurrent(ServerPlayer player, double value);

    default boolean supportsModifiers() {
        return false;
    }

    default List<AttributeModifier> modifiers(ServerPlayer player) {
        return List.of();
    }

    default void addModifier(ServerPlayer player, AttributeModifier modifier) {
        throw new UnsupportedOperationException("This vanilla binding does not support modifiers");
    }

    default boolean removeModifier(ServerPlayer player, String sourceId) {
        return false;
    }
}
