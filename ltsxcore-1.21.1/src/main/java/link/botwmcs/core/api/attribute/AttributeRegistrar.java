package link.botwmcs.core.api.attribute;

import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;

/**
 * Registration surface consumed by {@link LTSXAttributes}. Implementations enforce the registration
 * window (open until first server start), duplicate id rejection and namespace ownership
 * (id namespace must equal the registering module's modId).
 */
public interface AttributeRegistrar {
    void register(ResourceLocation id, Consumer<AttributeConfig> config);

    /** Registers a generic binding delegating to a vanilla {@link Attribute} instance. */
    void registerVanilla(Holder<Attribute> attribute);
}
