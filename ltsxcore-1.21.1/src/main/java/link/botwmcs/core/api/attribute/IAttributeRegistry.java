package link.botwmcs.core.api.attribute;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * Server-thread read view over registered LTSX attribute definitions. Definitions are code-registered
 * during module registration and frozen at first server start. Vanilla-backed attributes are resolved
 * by {@link VanillaAttributes}, not stored here.
 */
public interface IAttributeRegistry {
    long revision();

    /** Immutable snapshot of all registered definitions. */
    Map<ResourceLocation, AttributeDefinition> definitions();

    boolean isFrozen();

    default AttributeDefinition definition(ResourceLocation id) {
        AttributeDefinition definition = definitions().get(id);
        if (definition == null) {
            throw new IllegalArgumentException("Unknown attribute: " + id);
        }
        return definition;
    }
}
