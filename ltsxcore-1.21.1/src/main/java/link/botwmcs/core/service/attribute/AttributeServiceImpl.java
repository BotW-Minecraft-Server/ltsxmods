package link.botwmcs.core.service.attribute;

import com.mojang.logging.LogUtils;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import link.botwmcs.core.api.attribute.AttributeDefinition;
import link.botwmcs.core.api.attribute.AttributeModifier;
import link.botwmcs.core.api.attribute.AttributeOperation;
import link.botwmcs.core.api.attribute.AttributeSnapshot;
import link.botwmcs.core.api.attribute.IAttributeService;
import link.botwmcs.core.api.attribute.event.AttributeModifierChangedEvent;
import link.botwmcs.core.api.attribute.event.AttributeUnlockEvent;
import link.botwmcs.core.api.attribute.event.AttributeValueChangedEvent;
import link.botwmcs.core.service.attribute.PlayerAttributeContainer.Entry;
import link.botwmcs.core.service.attribute.vanilla.VanillaBinding;
import link.botwmcs.core.util.CoreKeys;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Routes attribute operations onto vanilla bindings (minecraft namespace) or the LTSX player
 * container, recomputes maxima from modifiers and fires attribute events. Server thread only.
 */
public final class AttributeServiceImpl implements IAttributeService {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final double DT_SECONDS = 0.05;

    private final AttributeRegistryImpl registry = new AttributeRegistryImpl();
    private final AttributeDirtyTracker dirty = new AttributeDirtyTracker();
    private final Map<UUID, PlayerAttributeContainer> containers = new ConcurrentHashMap<>();

    public AttributeRegistryImpl registry() {
        return registry;
    }

    /** Applies per-second regeneration rates and flushes delta sync once per tick; plan section 8.3. */
    public void tick(MinecraftServer server) {
        List<ResourceLocation> ids = registry.regenIds();
        if (!ids.isEmpty()) {
            Map<ResourceLocation, AttributeDefinition> definitions = registry.definitions();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                PlayerAttributeContainer container = container(player);
                boolean changed = false;
                for (ResourceLocation id : ids) {
                    AttributeDefinition definition = definitions.get(id);
                    if (definition == null) {
                        continue;
                    }
                    Entry entry = container.get(id);
                    if (entry == null || !entry.unlocked) {
                        continue;
                    }
                    if (player.isDeadOrDying() && !definition.regenWhileDead()) {
                        continue;
                    }
                    double max = computeMax(definition, entry.modifiers.values());
                    if (entry.value >= max) {
                        continue;
                    }
                    double before = entry.value;
                    entry.value = Math.min(max, entry.value + definition.regeneration() * DT_SECONDS);
                    changed = true;
                    dirty.mark(player.getUUID(), id);
                    NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before, entry.value,
                            AttributeValueChangedEvent.Cause.REGEN));
                }
                if (changed) {
                    commit(player);
                }
            }
        }
        AttributeNetworking.flushDirty(server, dirty);
    }

    public void remove(ServerPlayer player) {
        containers.remove(player.getUUID());
        dirty.clear(player.getUUID());
    }

    /** Reloads the persisted container after respawn; death policies are applied afterwards. */
    public void reloadPlayer(ServerPlayer player) {
        containers.put(player.getUUID(), PlayerAttributeContainer.load(player));
    }

    public void stop() {
        containers.clear();
        dirty.drain();
    }

    // ---------------------------------------------------------------- queries

    @Override
    public boolean isUnlocked(ServerPlayer player, ResourceLocation id) {
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            return binding.isUnlocked(player);
        }
        return entry(player, id).unlocked;
    }

    @Override
    public double getCurrent(ServerPlayer player, ResourceLocation id) {
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            return binding.getCurrent(player);
        }
        Entry entry = entry(player, id);
        return entry.unlocked ? entry.value : 0.0;
    }

    @Override
    public double getMax(ServerPlayer player, ResourceLocation id) {
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            return binding.getMax(player);
        }
        AttributeDefinition definition = registry.definition(id);
        Entry entry = entry(player, id);
        return entry.unlocked ? computeMax(definition, entry.modifiers.values()) : definition.baseMax();
    }

    @Override
    public AttributeSnapshot snapshot(ServerPlayer player, ResourceLocation id) {
        return new AttributeSnapshot(id, isUnlocked(player, id), getCurrent(player, id), getMax(player, id));
    }

    @Override
    public List<AttributeModifier> modifiers(ServerPlayer player, ResourceLocation id) {
        registry.definition(id);
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            return binding.modifiers(player);
        }
        Entry entry = container(player).get(id);
        return entry == null ? List.of() : List.copyOf(entry.modifiers.values());
    }

    // ---------------------------------------------------------------- unlock & lock

    @Override
    public boolean unlock(ServerPlayer player, ResourceLocation id) {
        registry.definition(id);
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            return false;
        }
        Entry entry = entry(player, id);
        if (entry.unlocked) {
            return false;
        }
        entry.unlocked = true;
        dirty.mark(player.getUUID(), id);
        commit(player);
        NeoForge.EVENT_BUS.post(new AttributeUnlockEvent(player, id));
        return true;
    }

    @Override
    public boolean lock(ServerPlayer player, ResourceLocation id) {
        registry.definition(id);
        if (registry.binding(id) != null) {
            return false;
        }
        Entry entry = entry(player, id);
        if (!entry.unlocked) {
            return false;
        }
        entry.unlocked = false;
        entry.value = 0.0;
        dirty.mark(player.getUUID(), id);
        commit(player);
        return true;
    }

    // ---------------------------------------------------------------- consumption

    @Override
    public boolean tryConsume(ServerPlayer player, ResourceLocation id, double amount) {
        validateAmount(amount);
        VanillaBinding binding = requireUsable(player, id);
        double before = binding != null ? binding.getCurrent(player) : currentOrZero(player, id);
        boolean consumed;
        if (binding != null) {
            consumed = binding.tryConsume(player, amount);
        } else {
            Entry entry = entry(player, id);
            if (!entry.unlocked || entry.value < amount) {
                return false;
            }
            entry.value -= amount;
            consumed = true;
            commit(player);
        }
        if (consumed) {
            dirty.mark(player.getUUID(), id);
            double after = binding != null ? binding.getCurrent(player) : currentOrZero(player, id);
            NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before, after,
                    AttributeValueChangedEvent.Cause.CONSUME));
        }
        return consumed;
    }

    @Override
    public boolean tryConsume(ServerPlayer player, ResourceLocation id, double amount, BooleanSupplier action) {
        if (!tryConsume(player, id, amount)) {
            return false;
        }
        boolean proceed;
        try {
            proceed = action.getAsBoolean();
        } catch (Throwable throwable) {
            restore(player, id, amount);
            rethrow(throwable);
            return false;
        }
        if (!proceed) {
            restore(player, id, amount);
        }
        return proceed;
    }

    private static void rethrow(Throwable throwable) {
        if (throwable instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (throwable instanceof Error error) {
            throw error;
        }
        throw new IllegalStateException("Attribute transaction action failed", throwable);
    }

    // ---------------------------------------------------------------- restore & set

    @Override
    public double restore(ServerPlayer player, ResourceLocation id, double amount) {
        validateAmount(amount);
        VanillaBinding binding = requireUsable(player, id);
        if (binding != null) {
            double before = binding.getCurrent(player);
            double applied = binding.restore(player, amount);
            if (applied != 0.0) {
                dirty.mark(player.getUUID(), id);
                NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before,
                        binding.getCurrent(player), AttributeValueChangedEvent.Cause.RESTORE));
            }
            return applied;
        }
        Entry entry = entry(player, id);
        if (!entry.unlocked) {
            return 0.0;
        }
        AttributeDefinition definition = registry.definition(id);
        double max = computeMax(definition, entry.modifiers.values());
        double applied = Math.min(amount, Math.max(0.0, max - entry.value));
        if (applied == 0.0) {
            return 0.0;
        }
        double before = entry.value;
        entry.value = Math.min(max, entry.value + applied);
        dirty.mark(player.getUUID(), id);
        commit(player);
        NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before, entry.value,
                AttributeValueChangedEvent.Cause.RESTORE));
        return entry.value - before;
    }

    @Override
    public void setCurrent(ServerPlayer player, ResourceLocation id, double value) {
        registry.definition(id);
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            double before = binding.getCurrent(player);
            binding.setCurrent(player, value);
            double after = binding.getCurrent(player);
            if (after != before) {
                dirty.mark(player.getUUID(), id);
            }
            NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before, after,
                    AttributeValueChangedEvent.Cause.SET));
            return;
        }
        Entry entry = entry(player, id);
        if (!entry.unlocked) {
            throw new IllegalStateException("Cannot set a locked attribute: " + id);
        }
        AttributeDefinition definition = registry.definition(id);
        double clamped = clamp(definition, entry.modifiers.values(), value);
        double before = entry.value;
        if (clamped == before) {
            return;
        }
        entry.value = clamped;
        dirty.mark(player.getUUID(), id);
        commit(player);
        NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before, clamped,
                AttributeValueChangedEvent.Cause.SET));
    }

    // ---------------------------------------------------------------- modifiers

    @Override
    public void addModifier(ServerPlayer player, ResourceLocation id, String sourceId, double amount) {
        addModifier(player, id, sourceId, amount, AttributeOperation.ADD_VALUE);
    }

    @Override
    public void addModifier(ServerPlayer player, ResourceLocation id, String sourceId, double amount,
            AttributeOperation operation) {
        registry.definition(id);
        AttributeModifier modifier = new AttributeModifier(sourceId, amount, operation);
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            boolean replaced = binding.removeModifier(player, sourceId);
            binding.addModifier(player, modifier);
            dirty.mark(player.getUUID(), id);
            NeoForge.EVENT_BUS.post(new AttributeModifierChangedEvent(player, id, modifier,
                    replaced ? AttributeModifierChangedEvent.Kind.REPLACED
                            : AttributeModifierChangedEvent.Kind.ADDED));
            return;
        }
        Entry entry = entry(player, id);
        AttributeModifier previous = entry.modifiers.put(sourceId, modifier);
        dirty.mark(player.getUUID(), id);
        commit(player);
        NeoForge.EVENT_BUS.post(new AttributeModifierChangedEvent(player, id, modifier,
                previous != null ? AttributeModifierChangedEvent.Kind.REPLACED
                        : AttributeModifierChangedEvent.Kind.ADDED));
        clampToMax(player, id, registry.definition(id), entry);
    }

    @Override
    public boolean removeModifier(ServerPlayer player, ResourceLocation id, String sourceId) {
        registry.definition(id);
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            List<AttributeModifier> before = binding.modifiers(player);
            boolean removed = binding.removeModifier(player, sourceId);
            if (removed) {
                dirty.mark(player.getUUID(), id);
                AttributeModifier removedModifier = before.stream()
                        .filter(modifier -> modifier.sourceId().equals(sourceId))
                        .findFirst()
                        .orElse(new AttributeModifier(sourceId, 0.0, AttributeOperation.ADD_VALUE));
                NeoForge.EVENT_BUS.post(new AttributeModifierChangedEvent(player, id, removedModifier,
                        AttributeModifierChangedEvent.Kind.REMOVED));
            }
            return removed;
        }
        Entry entry = entry(player, id);
        AttributeModifier removed = entry.modifiers.remove(sourceId);
        if (removed == null) {
            return false;
        }
        dirty.mark(player.getUUID(), id);
        commit(player);
        NeoForge.EVENT_BUS.post(new AttributeModifierChangedEvent(player, id, removed,
                AttributeModifierChangedEvent.Kind.REMOVED));
        clampToMax(player, id, registry.definition(id), entry);
        return true;
    }

    @Override
    public int clearModifiers(ServerPlayer player, ResourceLocation id) {
        registry.definition(id);
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            throw new UnsupportedOperationException(
                    "clearModifiers is not supported on vanilla binding " + id);
        }
        Entry entry = entry(player, id);
        if (entry.modifiers.isEmpty()) {
            return 0;
        }
        int count = entry.modifiers.size();
        for (AttributeModifier modifier : List.copyOf(entry.modifiers.values())) {
            entry.modifiers.remove(modifier.sourceId());
            NeoForge.EVENT_BUS.post(new AttributeModifierChangedEvent(player, id, modifier,
                    AttributeModifierChangedEvent.Kind.REMOVED));
        }
        dirty.mark(player.getUUID(), id);
        commit(player);
        clampToMax(player, id, registry.definition(id), entry);
        return count;
    }

    // ---------------------------------------------------------------- respawn policies

    void applyRespawnPolicies(ServerPlayer player) {
        boolean changed = false;
        for (Map.Entry<ResourceLocation, Entry> item : container(player).entries().entrySet()) {
            AttributeDefinition definition = registry.definitions().get(item.getKey());
            Entry entry = item.getValue();
            if (definition == null || !entry.unlocked
                    || definition.resetOnDeath() != AttributeDefinition.DeathPolicy.RESET_FULL) {
                continue;
            }
            double max = computeMax(definition, entry.modifiers.values());
            if (entry.value != max) {
                double before = entry.value;
                entry.value = max;
                changed = true;
                dirty.mark(player.getUUID(), item.getKey());
                NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, item.getKey(), before, max,
                        AttributeValueChangedEvent.Cause.DEATH_RESET));
            }
        }
        if (changed) {
            commit(player);
        }
    }

    // ---------------------------------------------------------------- helpers

    private VanillaBinding requireUsable(ServerPlayer player, ResourceLocation id) {
        VanillaBinding binding = registry.binding(id);
        if (binding != null) {
            return binding;
        }
        if (!entry(player, id).unlocked) {
            throw new IllegalStateException("Attribute is locked: " + id);
        }
        return null;
    }

    private double currentOrZero(ServerPlayer player, ResourceLocation id) {
        Entry entry = container(player).get(id);
        return entry != null && entry.unlocked ? entry.value : 0.0;
    }

    private Entry entry(ServerPlayer player, ResourceLocation id) {
        return container(player).entry(id);
    }

    private PlayerAttributeContainer container(ServerPlayer player) {
        return containers.computeIfAbsent(player.getUUID(), ignored -> PlayerAttributeContainer.load(player));
    }

    private void commit(ServerPlayer player) {
        container(player).commit(player);
    }

    private void clampToMax(ServerPlayer player, ResourceLocation id, AttributeDefinition definition, Entry entry) {
        if (!entry.unlocked) {
            return;
        }
        double max = computeMax(definition, entry.modifiers.values());
        double clamped = clamp(definition, entry.modifiers.values(), entry.value);
        if (clamped == entry.value) {
            return;
        }
        double before = entry.value;
        entry.value = clamped;
        commit(player);
        LOGGER.debug("{}Clamped {} of '{}' to {} (max {}).", CoreKeys.LOG_PREFIX, id,
                player.getGameProfile().getName(), clamped, max);
        NeoForge.EVENT_BUS.post(new AttributeValueChangedEvent(player, id, before, clamped,
                AttributeValueChangedEvent.Cause.CLAMP));
    }

    private static double clamp(AttributeDefinition definition, Collection<AttributeModifier> modifiers,
            double value) {
        double min = definition.minValue();
        double max = computeMax(definition, modifiers);
        return Math.max(min, Math.min(max, value));
    }

    /** Vanilla modifier order: additive sum, then multiplied-base, then each multiplied-total. */
    static double computeMax(AttributeDefinition definition, Collection<AttributeModifier> modifiers) {
        double value = definition.baseMax();
        double multipliedBase = 0.0;
        double multipliedTotal = 0.0;
        for (AttributeModifier modifier : modifiers) {
            switch (modifier.operation()) {
                case ADD_VALUE -> value += modifier.amount();
                case ADD_MULTIPLIED_BASE -> multipliedBase += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> multipliedTotal += modifier.amount();
            }
        }
        value *= 1.0 + multipliedBase;
        value *= 1.0 + multipliedTotal;
        return Math.max(definition.minValue(), value);
    }

    private static void validateAmount(double amount) {
        if (!Double.isFinite(amount) || amount < 0.0) {
            throw new IllegalArgumentException("amount must be finite and >= 0, got " + amount);
        }
    }
}
