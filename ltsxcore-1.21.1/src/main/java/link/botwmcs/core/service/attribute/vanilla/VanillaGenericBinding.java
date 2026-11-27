package link.botwmcs.core.service.attribute.vanilla;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import link.botwmcs.core.api.attribute.AttributeModifier;
import link.botwmcs.core.api.attribute.AttributeOperation;
import link.botwmcs.core.api.attribute.VanillaAttributes;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

/**
 * Delegates to the player's vanilla {@link AttributeInstance}. Consume and setCurrent adjust the
 * base value, floored at 0; the effective value stays vanilla-computed. Modifiers are stored as
 * permanent vanilla modifiers keyed by the parsed source id, so relogging and death keep them.
 */
public final class VanillaGenericBinding implements VanillaBinding {
    private final Holder<Attribute> attribute;

    public VanillaGenericBinding(Holder<Attribute> attribute) {
        this.attribute = Objects.requireNonNull(attribute, "attribute");
    }

    private AttributeInstance instance(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            throw new IllegalArgumentException("Player lacks attribute " + VanillaAttributes.id(attribute));
        }
        return instance;
    }

    @Override
    public boolean isUnlocked(ServerPlayer player) {
        return true;
    }

    @Override
    public double getCurrent(ServerPlayer player) {
        return instance(player).getValue();
    }

    @Override
    public double getMax(ServerPlayer player) {
        return instance(player).getValue();
    }

    @Override
    public double restore(ServerPlayer player, double amount) {
        return 0.0;
    }

    @Override
    public boolean tryConsume(ServerPlayer player, double amount) {
        AttributeInstance instance = instance(player);
        double base = instance.getBaseValue();
        if (base < amount) {
            return false;
        }
        instance.setBaseValue(base - amount);
        return true;
    }

    @Override
    public void setCurrent(ServerPlayer player, double value) {
        instance(player).setBaseValue(Math.max(0.0, value));
    }

    @Override
    public boolean supportsModifiers() {
        return true;
    }

    @Override
    public List<AttributeModifier> modifiers(ServerPlayer player) {
        Collection<net.minecraft.world.entity.ai.attributes.AttributeModifier> modifiers = instance(player).getModifiers();
        return modifiers.stream()
                .map(modifier -> new AttributeModifier(modifier.id().toString(), modifier.amount(),
                        AttributeOperation.of(modifier.operation())))
                .toList();
    }

    @Override
    public void addModifier(ServerPlayer player, AttributeModifier modifier) {
        AttributeInstance instance = instance(player);
        ResourceLocation key = key(modifier.sourceId());
        instance.removeModifier(key);
        instance.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                key, modifier.amount(), modifier.operation().vanilla()));
    }

    @Override
    public boolean removeModifier(ServerPlayer player, String sourceId) {
        ResourceLocation key = ResourceLocation.tryParse(sourceId);
        return key != null && instance(player).removeModifier(key);
    }

    private static ResourceLocation key(String sourceId) {
        ResourceLocation key = ResourceLocation.tryParse(sourceId);
        if (key == null) {
            throw new IllegalArgumentException("sourceId is not a valid ResourceLocation: " + sourceId);
        }
        return key;
    }
}
