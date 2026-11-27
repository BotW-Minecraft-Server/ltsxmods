package link.botwmcs.core.service.attribute;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import link.botwmcs.core.api.attribute.AttributeConfig;
import link.botwmcs.core.api.attribute.AttributeDefinition;
import link.botwmcs.core.api.attribute.AttributeRegistrar;
import link.botwmcs.core.api.attribute.IAttributeRegistry;
import link.botwmcs.core.api.attribute.VanillaAttributes;
import link.botwmcs.core.module.ModuleManager;
import link.botwmcs.core.service.attribute.vanilla.VanillaAirBinding;
import link.botwmcs.core.service.attribute.vanilla.VanillaBinding;
import link.botwmcs.core.service.attribute.vanilla.VanillaGenericBinding;
import link.botwmcs.core.service.attribute.vanilla.VanillaHealthBinding;
import link.botwmcs.core.service.attribute.vanilla.VanillaHungerBinding;
import link.botwmcs.core.service.attribute.vanilla.VanillaXpLevelBinding;
import link.botwmcs.core.service.attribute.vanilla.VanillaXpPointsBinding;
import link.botwmcs.core.util.CoreIds;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;

/**
 * Attribute registry: LTSX definitions plus vanilla bindings, both frozen at first server start.
 * Namespace ownership is enforced against the module currently inside onRegister; core-internal
 * registrations (builtins, debug) must use the ltsxcore namespace.
 */
public final class AttributeRegistryImpl implements IAttributeRegistry, AttributeRegistrar {
    private final Map<ResourceLocation, AttributeDefinition> definitions = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, VanillaBinding> vanillaBindings = new ConcurrentHashMap<>();
    private final AtomicLong revision = new AtomicLong();
    private volatile boolean frozen;
    private volatile List<ResourceLocation> regenIndex;

    void registerBuiltins() {
        putVanilla(VanillaAttributes.HEALTH, new VanillaHealthBinding());
        putVanilla(VanillaAttributes.HUNGER, new VanillaHungerBinding());
        putVanilla(VanillaAttributes.XP_LEVEL, new VanillaXpLevelBinding());
        putVanilla(VanillaAttributes.XP_POINTS, new VanillaXpPointsBinding());
        putVanilla(VanillaAttributes.AIR, new VanillaAirBinding());
    }

    @Override
    public void register(ResourceLocation id, Consumer<AttributeConfig> config) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(config, "config");
        assertRegistrationOpen();
        String moduleId = ModuleManager.currentRegisteringModule();
        String owner = moduleId == null ? CoreIds.MOD_ID : moduleId;
        if (!id.getNamespace().equals(owner)) {
            throw new IllegalArgumentException("Attribute id namespace '" + id.getNamespace()
                    + "' does not match registering module '" + owner + "'");
        }
        AttributeConfig attributeConfig = new AttributeConfig();
        config.accept(attributeConfig);
        if (definitions.putIfAbsent(id, attributeConfig.build(id)) != null) {
            throw new IllegalStateException("Duplicate attribute registration: " + id);
        }
        revision.incrementAndGet();
    }

    @Override
    public void registerVanilla(Holder<Attribute> attribute) {
        Objects.requireNonNull(attribute, "attribute");
        assertRegistrationOpen();
        putVanilla(VanillaAttributes.id(attribute), new VanillaGenericBinding(attribute));
    }

    private void putVanilla(ResourceLocation id, VanillaBinding binding) {
        if (vanillaBindings.putIfAbsent(id, binding) != null) {
            throw new IllegalStateException("Duplicate vanilla attribute binding: " + id);
        }
        revision.incrementAndGet();
    }

    private void assertRegistrationOpen() {
        if (frozen) {
            throw new IllegalStateException("Attribute registry is frozen; register during module registration");
        }
    }

    void freeze() {
        if (frozen) {
            return;
        }
        frozen = true;
        revision.incrementAndGet();
    }

    VanillaBinding binding(ResourceLocation id) {
        return vanillaBindings.get(id);
    }

    Set<ResourceLocation> vanillaIds() {
        return Set.copyOf(vanillaBindings.keySet());
    }

    @Override
    public long revision() {
        return revision.get();
    }

    @Override
    public Map<ResourceLocation, AttributeDefinition> definitions() {
        return Map.copyOf(definitions);
    }

    @Override
    public boolean isFrozen() {
        return frozen;
    }

    /** Regen-enabled ids, cached after freeze since definitions cannot change then. */
    List<ResourceLocation> regenIds() {
        List<ResourceLocation> index = regenIndex;
        if (index == null) {
            index = definitions.entrySet().stream()
                    .filter(item -> item.getValue().regeneration() > 0)
                    .map(Map.Entry::getKey)
                    .sorted()
                    .toList();
            regenIndex = index;
        }
        return index;
    }
}
