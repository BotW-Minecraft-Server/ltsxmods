package link.botwmcs.core.api.attribute;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Registration DSL for one LTSX attribute, consumed inside
 * {@code LTSXAttributes.register(id, config -> ...)}.
 * <p>
 * Units: {@code regeneration} is per second. Field defaults follow the attribute plan's default table.
 */
public final class AttributeConfig {
    private double baseMax;
    private double minValue;
    private double regeneration;
    private boolean hiddenUntilUnlocked;
    private AttributeDefinition.DeathPolicy resetOnDeath = AttributeDefinition.DeathPolicy.KEEP;
    private boolean regenWhileDead;
    private boolean synced = true;
    private double syncThreshold = 1.0E-3;
    private Component displayName;
    private int displayColor;

    public AttributeConfig baseMax(double value) {
        this.baseMax = value;
        return this;
    }

    public AttributeConfig minValue(double value) {
        this.minValue = value;
        return this;
    }

    public AttributeConfig regeneration(double perSecond) {
        this.regeneration = perSecond;
        return this;
    }

    public AttributeConfig hiddenUntilUnlocked(boolean value) {
        this.hiddenUntilUnlocked = value;
        return this;
    }

    public AttributeConfig resetOnDeath(AttributeDefinition.DeathPolicy policy) {
        this.resetOnDeath = policy;
        return this;
    }

    public AttributeConfig regenWhileDead(boolean value) {
        this.regenWhileDead = value;
        return this;
    }

    public AttributeConfig synced(boolean value) {
        this.synced = value;
        return this;
    }

    public AttributeConfig syncThreshold(double value) {
        this.syncThreshold = value;
        return this;
    }

    /** Optional display metadata; core never renders it, it is only synced for UI modules. */
    public AttributeConfig displayName(Component value) {
        this.displayName = value;
        return this;
    }

    public AttributeConfig displayColor(int argb) {
        this.displayColor = argb;
        return this;
    }

    public AttributeDefinition build(ResourceLocation id) {
        return new AttributeDefinition(id, baseMax, minValue, regeneration, hiddenUntilUnlocked,
                resetOnDeath, regenWhileDead, synced, syncThreshold, displayName, displayColor);
    }
}
