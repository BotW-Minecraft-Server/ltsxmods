package link.botwmcs.core.api.attribute;

import net.minecraft.resources.ResourceLocation;

/** Immutable read view of one attribute for one player. */
public record AttributeSnapshot(ResourceLocation id, boolean unlocked, double current, double max) {
}
