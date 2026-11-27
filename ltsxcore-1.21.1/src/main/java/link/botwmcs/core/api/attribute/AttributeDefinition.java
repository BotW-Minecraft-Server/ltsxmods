package link.botwmcs.core.api.attribute;

import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Immutable code-registered definition of one LTSX attribute. Definitions are frozen at first server
 * start; see the attribute plan for the default value table.
 */
public record AttributeDefinition(
        ResourceLocation id,
        double baseMax,
        double minValue,
        double regeneration,
        boolean hiddenUntilUnlocked,
        DeathPolicy resetOnDeath,
        boolean regenWhileDead,
        boolean synced,
        double syncThreshold,
        Component displayName,
        int displayColor
) {
    public enum DeathPolicy {
        /** Keep the stored current value through death. */
        KEEP,
        /** Reset the current value to max on respawn. */
        RESET_FULL
    }

    public AttributeDefinition {
        Objects.requireNonNull(id, "id");
        if (!Double.isFinite(baseMax) || baseMax < 0.0) {
            throw new IllegalArgumentException("baseMax must be finite and >= 0 for " + id);
        }
        if (!Double.isFinite(minValue) || minValue < 0.0) {
            throw new IllegalArgumentException("minValue must be finite and >= 0 for " + id);
        }
        if (minValue > baseMax) {
            throw new IllegalArgumentException("minValue must not exceed baseMax for " + id);
        }
        if (!Double.isFinite(regeneration) || regeneration < 0.0) {
            throw new IllegalArgumentException("regeneration must be finite and >= 0 for " + id);
        }
        resetOnDeath = resetOnDeath == null ? DeathPolicy.KEEP : resetOnDeath;
        if (!Double.isFinite(syncThreshold) || syncThreshold < 0.0) {
            throw new IllegalArgumentException("syncThreshold must be finite and >= 0 for " + id);
        }
    }
}
