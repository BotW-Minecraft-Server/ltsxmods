package link.botwmcs.core.api.attribute;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;

/**
 * Catalog of vanilla-backed attribute ids. Vanilla state is never mirrored into playerData; the API
 * delegates to vanilla getters/setters and vanilla {@link net.minecraft.world.entity.ai.attributes.AttributeInstance}
 * modifiers, so generic ids resolve as {@code minecraft:<path>} of the vanilla attribute.
 * <p>
 * Vanilla stats without an attribute instance (hunger, experience, air) get dedicated bindings and do
 * not support modifiers in phase one.
 */
public final class VanillaAttributes {
    public static final ResourceLocation HEALTH = ResourceLocation.withDefaultNamespace("health");
    public static final ResourceLocation HUNGER = ResourceLocation.withDefaultNamespace("hunger");
    public static final ResourceLocation XP_LEVEL = ResourceLocation.withDefaultNamespace("xp_level");
    public static final ResourceLocation XP_POINTS = ResourceLocation.withDefaultNamespace("xp_points");
    public static final ResourceLocation AIR = ResourceLocation.withDefaultNamespace("air");

    private VanillaAttributes() {
    }

    /** Resolves the LTSX id of a vanilla attribute holder, e.g. {@code minecraft:max_health}. */
    public static ResourceLocation id(Holder<Attribute> attribute) {
        return ResourceLocation.withDefaultNamespace(attribute.unwrapKey().orElseThrow(
                () -> new IllegalArgumentException("Attribute holder has no registry key")).location().getPath());
    }

    public static boolean isVanillaId(ResourceLocation id) {
        return id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
    }
}
