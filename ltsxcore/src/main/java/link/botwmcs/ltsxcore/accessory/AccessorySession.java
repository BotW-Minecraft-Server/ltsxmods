package link.botwmcs.ltsxcore.accessory;

import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketsApi;
import link.botwmcs.ltsxcore.api.accessory.AccessoryBehavior;
import link.botwmcs.ltsxcore.api.accessory.AccessoryContext.Cause;
import link.botwmcs.ltsxcore.api.accessory.AccessoryContext;
import link.botwmcs.ltsxcore.api.accessory.AccessoryDefinition;
import link.botwmcs.ltsxcore.api.accessory.AccessoryDropRule;
import link.botwmcs.ltsxcore.api.accessory.AccessoryEvents;
import link.botwmcs.ltsxcore.api.accessory.AccessoryResult;
import link.botwmcs.ltsxcore.api.accessory.AccessorySlot;
import link.botwmcs.ltsxcore.api.accessory.ModuleAccessories;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.management.ModuleManagement;
import link.botwmcs.ltsxcore.api.module.ModuleRuntime;
import link.botwmcs.ltsxcore.api.permission.ModulePermissions;
import link.botwmcs.ltsxcore.command.CommandOrigin;
import link.botwmcs.ltsxcore.networking.NetworkSession;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import static link.botwmcs.ltsxcore.api.accessory.AccessoryResult.*;

public final class AccessorySession {
    private record Binding(AccessoryBehavior behavior, ModulePermissions permissions, AccessoryMetrics metrics) {}

    // The snapshot survives in-place edits. Identity lets us tell those edits from a different piece.
    private record Observed(WeakReference<ItemStack> original, ItemStack stack, boolean active) {
        Observed(ItemStack live, boolean active) {
            this(new WeakReference<>(live), live.copy(), active);
        }
    }

    final AccessoryCatalog catalog;
    private MinecraftServer server;
    private PermissionSession permissions;
    private final Map<Item, Binding> bindings = new IdentityHashMap<>();
    private final Map<String, AccessoryMetrics> reports = new HashMap<>();
    private final Map<LivingEntity, Map<AccessorySlot, Observed>> observed = new IdentityHashMap<>();
    private final Set<LivingEntity> blocked = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean running, busy;
    private ServerPlayer actor;
    private Cause cause;
    private AccessoryResult denial;

    public AccessorySession(MinecraftServer server, AccessoryCatalog catalog, PermissionSession permissions) {
        this.server = server;
        this.catalog = catalog;
        this.permissions = permissions;
    }

    public ModuleAccessories forModule(String id, ModuleManagement management) {
        long items = catalog.items().stream().filter(d -> id.equals(AccessoryCatalog.owner(d.item()))).count();
        long slots = catalog.layout().stream().filter(d -> id.equals(catalog.owner(d.id()))).count();
        if (items + slots > 0) reports.put(id, new AccessoryMetrics(management, items, slots));
        return new AccessoryOperations(this, id);
    }

    public void bind(ModuleRuntime runtime) {
        for (var d : catalog.items()) {
            if (runtime.moduleId().equals(AccessoryCatalog.owner(d.item()))) {
                var behavior = Objects.requireNonNull(d.behavior().apply(runtime), "Missing accessory behavior");
                bindings.put(d.item(), new Binding(behavior, runtime.permissions(), reports.get(runtime.moduleId())));
            }
        }
    }

    public void start() {
        running = true;
        if (!catalog.layout().isEmpty()) {
            TrinketsBridge.start(server, this);
            for (var level : server.getAllLevels()) {
                for (var entity : level.getAllEntities()) if (entity instanceof LivingEntity wearer) restore(wearer);
            }
        }
        tick();
    }

    public void tick() { reports.values().forEach(AccessoryMetrics::publish); }

    public void close() {
        running = false;
        TrinketsBridge.close(server, this);
        List.copyOf(observed.keySet()).forEach(this::forget);
        blocked.clear();
        bindings.clear();
        reports.clear();
        permissions = null;
        server = null;
    }

    boolean valid(LivingEntity entity) {
        if (!running) return false;
        if (!server.isSameThread()) throw new IllegalStateException("Accessory access outside server thread");
        return entity != null && entity.isAlive() && !entity.isRemoved() && entity.level() instanceof ServerLevel level
                && level.getServer() == server && server.getLevel(level.dimension()) == level
                && level.getEntity(entity.getUUID()) == entity && (!(entity instanceof ServerPlayer player)
                || server.getPlayerList().getPlayer(player.getUUID()) == player && !player.hasDisconnected());
    }

    ServerPlayer player(ActionContext action) {
        if (action == null || !running) return null;
        var sender = NetworkSession.activePlayer(action, permissions);
        return sender != null ? sender : CommandOrigin.activePlayer(action, permissions);
    }

    private boolean controls(ServerPlayer player, LivingEntity entity) {
        return valid(player) && !player.isSpectator() && (player == entity ||
                entity instanceof OwnableEntity pet && player.level() == entity.level()
                        && pet.getOwner() == player && player.distanceToSqr(entity) <= 64);
    }

    AccessoryResult use(ServerPlayer player, InteractionHand hand) {
        var item = player.getItemInHand(hand).getItem();
        var view = new AccessoryOperations(this, AccessoryCatalog.owner(item));
        int index = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : Inventory.SLOT_OFFHAND;
        return execute(player, player, Cause.NATIVE, () -> view.quick(player, player, view.capture(player, index)));
    }

    AccessoryResult execute(LivingEntity wearer, ServerPlayer sender, Cause reason, Supplier<AccessoryResult> operation) {
        if (!valid(wearer)) return UNAVAILABLE;
        if (blocked.contains(wearer) || blocked.contains(sender)) return BACKEND_FAILED;
        if (busy) return BUSY;
        if ((reason == Cause.REQUEST || reason == Cause.NATIVE) && !controls(sender, wearer)) return PERMISSION_DENIED;
        busy = true;
        actor = sender;
        cause = reason;
        denial = null;
        try {
            return operation.get();
        } catch (RuntimeException error) {
            LoggerFactory.getLogger("ltsxcore/accessory").error("Accessory operation failed ({})", error.getClass().getName());
            return BACKEND_FAILED;
        } finally {
            actor = null;
            cause = null;
            busy = false;
        }
    }

    void failed(LivingEntity entity, String module, boolean restored) {
        var metrics = reports.get(module);
        if (metrics != null) metrics.error();
        if (!restored) {
            blocked.add(entity);
            if (actor != null) blocked.add(actor);
        }
        LoggerFactory.getLogger("ltsxcore/accessory").error("Transfer failed for {}, rollback verified={}", module, restored);
    }

    void error(AccessoryDefinition d, RuntimeException error) {
        bindings.get(d.item()).metrics.error();
        LoggerFactory.getLogger("ltsxcore/accessory").warn("Accessory callback failed for {} ({})",
                BuiltInRegistries.ITEM.getKey(d.item()), error.getClass().getName());
    }

    AccessoryResult denied(AccessoryResult fallback) { return denial == null ? fallback : denial; }

    boolean allowed(LivingEntity wearer, ItemStack stack, AccessorySlot slot, boolean equip) {
        var d = catalog.item(stack.getItem());
        var binding = bindings.get(stack.getItem());
        if (binding == null || blocked.contains(wearer) || !valid(wearer)) return false;
        var sender = actor != null ? actor : wearer instanceof ServerPlayer player ? player : null;
        if (!controls(sender, wearer)) return false;
        boolean previous = busy;
        busy = true;
        denial = null;
        try {
            if (d.permission() != null && !binding.permissions.check(sender, d.permission()).allowed()) {
                denial = PERMISSION_DENIED;
            } else {
                var context = new AccessoryContext(wearer, slot, stack, !equip && active(wearer, slot),
                        cause == null ? Cause.NATIVE : cause, cause == Cause.CAPACITY ? null : sender);
                if (equip ? binding.behavior.canEquip(context) : binding.behavior.canUnequip(context)) return true;
            }
        } catch (RuntimeException error) {
            error(d, error);
        } finally {
            busy = previous;
        }
        binding.metrics.reject();
        return false;
    }

    private boolean active(LivingEntity entity, AccessorySlot slot) {
        var value = observed.getOrDefault(entity, Map.of()).get(slot);
        return value != null && value.active;
    }

    AccessoryDropRule dropRule(LivingEntity entity, ItemStack stack, TrinketSlotAccess ref) {
        var d = catalog.item(stack.getItem());
        var slot = TrinketsBridge.slot(ref);
        if (slot == null) return d.dropRule();
        boolean previous = busy;
        busy = true;
        try {
            var ctx = new AccessoryContext(entity, slot, stack, active(entity, slot), Cause.DEATH, null);
            var rule = Objects.requireNonNull(bindings.get(d.item()).behavior.getDropRule(ctx));
            return rule == AccessoryDropRule.DEFAULT ? d.dropRule() : rule;
        } catch (RuntimeException error) {
            error(d, error);
            return d.dropRule();
        } finally {
            busy = previous;
        }
    }

    void restore(LivingEntity entity) {
        if (catalog.layout().stream().noneMatch(slot -> slot.entities().contains(entity.getType()))) return;
        TrinketsApi.getAttachment(entity).forEach((ref, stack) -> {
            if (!stack.isEmpty()) observe(entity, ref, Cause.RESTORE);
        });
    }

    void forget(LivingEntity entity) {
        blocked.remove(entity);
        var state = observed.remove(entity);
        if (state != null) state.forEach((slot, old) -> {
            var d = catalog.item(old.stack.getItem());
            if (old.active) modifiers(entity, slot, d, false);
            bindings.get(d.item()).metrics.change(-1, old.active ? -1 : 0);
        });
    }

    // A value-preserving copy is invisible to Trinkets' delta detection. In particular, cosmetic
    // slots do not tick, so the next observation might already include a durability change.
    void rebindCopy(LivingEntity entity, AccessorySlot slot, ItemStack live) {
        var state = observed.get(entity);
        var old = state == null ? null : state.get(slot);
        if (old != null && !old.original.refersTo(live) && ItemStack.matches(old.stack, live)) {
            state.put(slot, new Observed(new WeakReference<>(live), old.stack, old.active));
        }
    }

    void observe(LivingEntity entity, TrinketSlotAccess ref, Cause reason) {
        observe(entity, ref, reason, ItemStack.EMPTY);
    }

    void observe(LivingEntity entity, TrinketSlotAccess ref, Cause reason, ItemStack outgoing) {
        if (!running || entity.isRemoved() || busy && (reason == Cause.NATIVE || reason == Cause.TICK)) return;
        var slot = TrinketsBridge.slot(ref);
        if (slot == null) return;
        boolean previous = busy;
        busy = true;
        try {
            reconcile(entity, ref, slot, reason, outgoing);
        } finally {
            busy = previous;
        }
    }

    void committed(LivingEntity entity, TrinketSlotAccess ref, ItemStack outgoing) {
        reconcile(entity, ref, TrinketsBridge.slot(ref), cause, outgoing);
    }

    private void reconcile(LivingEntity entity, TrinketSlotAccess ref, AccessorySlot slot, Cause reason, ItemStack outgoing) {
        var state = observed.get(entity);
        var old = state == null ? null : state.get(slot);
        var stack = ref.get();
        var d = catalog.item(stack.getItem());
        boolean differentStack = old != null && !old.original.refersTo(stack);
        boolean differentValue = old != null && !ItemStack.matches(old.stack, stack);
        // A tick can see the swap before Trinkets reports it. Reload and rollback can copy an
        // unchanged stack, so only an explicit swap or a change of both identity and value counts.
        if (old != null && (!outgoing.isEmpty() || d == null || (differentStack && differentValue))) {
            state.remove(slot);
            if (state.isEmpty()) observed.remove(entity);
            var removed = catalog.item(old.stack.getItem());
            var binding = bindings.get(removed.item());
            if (old.active) modifiers(entity, slot, removed, false);
            TrinketsBridge.active(entity, ref, true);
            binding.metrics.change(-1, old.active ? -1 : 0);
            if (reason != Cause.RESTORE) {
                var last = outgoing.is(removed.item()) ? outgoing : old.stack;
                var ctx = new AccessoryContext(entity, slot, last, old.active,
                        entity.isDeadOrDying() ? Cause.DEATH : reason, actor);
                binding.metrics.unequip();
                notify(removed, () -> binding.behavior.onUnequip(ctx));
                AccessoryEvents.UNEQUIPPED.invoker().changed(ctx);
                if (reason == Cause.BREAK) {
                    notify(removed, () -> binding.behavior.onBreak(ctx));
                    AccessoryEvents.BROKEN.invoker().changed(ctx);
                }
            }
            old = null;
        }
        if (d == null) return;
        var binding = bindings.get(d.item());
        boolean enabled = !slot.cosmetic() && TrinketsBridge.matches(stack, ref, entity);
        if (enabled) {
            try {
                enabled = binding.behavior.canApplyEffects(new AccessoryContext(entity, slot, stack,
                        old != null && old.active, reason, actor));
            } catch (RuntimeException error) {
                error(d, error);
                enabled = false;
            }
        }
        TrinketsBridge.active(entity, ref, enabled);
        enabled &= ref.canApplyEffects();
        boolean changed = old == null || old.active != enabled;
        if (changed || differentStack || differentValue) {
            observed.computeIfAbsent(entity, ignored -> new HashMap<>()).put(slot, new Observed(stack, enabled));
        }
        if (changed) {
            if (enabled || old != null) modifiers(entity, slot, d, enabled);
            binding.metrics.change(old == null ? 1 : 0, enabled ? 1 : old == null ? 0 : -1);
            if (reason != Cause.RESTORE) {
                var ctx = new AccessoryContext(entity, slot, stack, enabled, reason, actor);
                if (old == null) {
                    binding.metrics.equip();
                    notify(d, () -> binding.behavior.onEquip(ctx));
                    AccessoryEvents.EQUIPPED.invoker().changed(ctx);
                } else AccessoryEvents.ACTIVATION_CHANGED.invoker().changed(ctx);
            }
        }
        if (enabled && reason == Cause.TICK && d.tickInterval() > 0 && entity.tickCount % d.tickInterval() == 0) {
            var ctx = new AccessoryContext(entity, slot, stack, true, reason, null);
            long before = System.nanoTime();
            notify(d, () -> binding.behavior.onTick(ctx));
            binding.metrics.tick(System.nanoTime() - before);
        }
    }

    private void notify(AccessoryDefinition d, Runnable callback) {
        try { callback.run(); }
        catch (RuntimeException error) { error(d, error); }
    }

    private static void modifiers(LivingEntity entity, AccessorySlot slot, AccessoryDefinition d, boolean add) {
        var item = BuiltInRegistries.ITEM.getKey(d.item());
        for (int i = 0; i < d.attributes().size(); i++) {
            var bonus = d.attributes().get(i);
            var instance = entity.getAttribute(bonus.attribute());
            if (instance == null) continue;
            var id = Identifier.fromNamespaceAndPath(item.getNamespace(), "accessory/" + AccessoryCatalog.key(item)
                    + "/" + AccessoryCatalog.key(slot.id()) + "/" + slot.index() + "/" + i);
            if (add) instance.addOrUpdateTransientModifier(new AttributeModifier(id, bonus.amount(), bonus.operation()));
            else instance.removeModifier(id);
        }
    }
}
