package link.botwmcs.ltsxcore.accessory;

import eu.pb4.trinkets.api.TrinketInventory;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketSlotUtils;
import eu.pb4.trinkets.api.TrinketsApi;
import link.botwmcs.ltsxcore.api.accessory.AccessoryContext.Cause;
import link.botwmcs.ltsxcore.api.accessory.AccessoryEntry;
import link.botwmcs.ltsxcore.api.accessory.AccessoryResult;
import link.botwmcs.ltsxcore.api.accessory.AccessorySlot;
import link.botwmcs.ltsxcore.api.accessory.InventorySource;
import link.botwmcs.ltsxcore.api.accessory.ModuleAccessories;
import link.botwmcs.ltsxcore.api.accessory.SlotDefinition;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static link.botwmcs.ltsxcore.api.accessory.AccessoryResult.*;

final class AccessoryOperations extends AccessoryReader implements ModuleAccessories {
    private final AccessorySession session;
    private final String module;

    AccessoryOperations(AccessorySession session, String module) {
        super(session.catalog);
        this.session = session;
        this.module = module;
    }

    @Override protected void validate(LivingEntity entity) {
        if (!session.valid(entity)) throw new IllegalStateException("Unavailable accessory wearer");
    }

    private record Source(AccessoryOperations issuer, ServerPlayer player, int index,
                          ItemStack original, ItemStack snapshot) implements InventorySource {
        boolean unchanged() {
            var current = player.getInventory().getItem(index);
            return current == original && ItemStack.matches(snapshot, current);
        }
    }

    @Override public InventorySource source(ServerPlayer player, int index) {
        validate(player);
        if (index < 0 || index >= Inventory.INVENTORY_SIZE) throw new IllegalArgumentException("Invalid inventory index");
        return capture(player, index);
    }

    Source capture(ServerPlayer player, int index) {
        var stack = player.getInventory().getItem(index);
        return new Source(this, player, index, stack, stack.copy());
    }

    @Override public AccessoryResult canEquip(ActionContext a, LivingEntity e, InventorySource src, AccessorySlot slot) {
        return request(a, e, src, slot, null, true);
    }

    @Override public AccessoryResult equip(ActionContext a, LivingEntity e, InventorySource src, AccessorySlot slot) {
        return request(a, e, src, slot, null, false);
    }

    @Override public AccessoryResult replace(ActionContext a, LivingEntity e, InventorySource src, AccessoryEntry old) {
        if (src == null) return INVALID_ITEM;
        return request(a, e, src, old.slot(), old, false);
    }

    @Override public AccessoryResult canUnequip(ActionContext a, LivingEntity e, AccessoryEntry old) {
        return request(a, e, null, old.slot(), old, true);
    }

    @Override public AccessoryResult unequip(ActionContext a, LivingEntity e, AccessoryEntry old) {
        return request(a, e, null, old.slot(), old, false);
    }

    private AccessoryResult request(ActionContext action, LivingEntity entity, InventorySource source,
                                    AccessorySlot target, AccessoryEntry old, boolean preview) {
        var actor = session.player(action);
        return session.execute(entity, actor, Cause.REQUEST,
                () -> move(actor, entity, source, target, old, preview));
    }

    @Override public AccessoryResult quickEquip(ActionContext action, LivingEntity entity, InventorySource source) {
        var actor = session.player(action);
        return session.execute(entity, actor, Cause.REQUEST, () -> quick(actor, entity, source));
    }

    AccessoryResult quick(ServerPlayer actor, LivingEntity entity, InventorySource source) {
        if (!(source instanceof Source src) || src.issuer != this || actor != src.player || !src.unchanged()) {
            return SOURCE_CHANGED;
        }
        var d = session.catalog.item(src.snapshot.getItem());
        if (d == null) return INVALID_ITEM;
        var result = INVALID_SLOT;
        for (var layout : slots(entity)) {
            if (!d.slots().contains(layout.id())) continue;
            if (result == INVALID_SLOT) result = SLOT_OCCUPIED;
            var inv = inventory(entity, layout.id());
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (!inv.getItem(i).isEmpty()) continue;
                result = move(actor, entity, src, new AccessorySlot(layout.id(), i), null, false);
                if (result != EQUIP_DENIED && result != INVALID_ITEM) return result;
            }
        }
        return result;
    }

    private AccessoryResult move(ServerPlayer actor, LivingEntity wearer, InventorySource source,
                                 AccessorySlot slot, AccessoryEntry expected, boolean preview) {
        var ref = access(wearer, slot);
        if (ref == null) return INVALID_SLOT;
        var old = ref.get().copy();
        if (expected == null && !old.isEmpty()) return SLOT_OCCUPIED;
        if (expected != null && (old.isEmpty() || !expected.matches(ref.get()))) return SOURCE_CHANGED;
        Source src = null;
        if (source != null) {
            if (!(source instanceof Source s) || s.issuer != this || actor != s.player || !s.unchanged()) return SOURCE_CHANGED;
            src = s;
        }
        if (src == null && expected == null || src != null && src.snapshot.isEmpty()) return INVALID_ITEM;
        var input = src == null ? ItemStack.EMPTY : src.snapshot;
        var next = input.copyWithCount(1);
        var inventory = actor.getInventory();
        var changes = new ArrayList<Change>();
        if (src != null) {
            var remaining = input.copyWithCount(input.getCount() - 1);
            changes.add(new Change(src.index, input, remaining.isEmpty() ? old : remaining));
        }
        if (!old.isEmpty()) {
            if (session.catalog.item(old.getItem()) == null || !TrinketSlotUtils.mayPickup(ref, old.copy())) {
                return session.denied(UNEQUIP_DENIED);
            }
            if (input.getCount() != 1 && !reserve(inventory, changes, old)) return INVENTORY_FULL;
        }
        if (src != null) {
            if (!TrinketsBridge.matches(next, ref, wearer)) return INVALID_ITEM;
            if (ref.maxStackSize(next) < 1 || !TrinketSlotUtils.mayPlace(ref, next.copy())) {
                return session.denied(EQUIP_DENIED);
            }
        }
        if (!session.valid(actor) || !session.valid(wearer) || src != null && !src.unchanged()
                || !ref.isValid() || !ItemStack.matches(old, ref.get()) || expected != null && !expected.matches(ref.get())
                || !verify(inventory, changes, false)) {
            return SOURCE_CHANGED;
        }
        if (preview) return SUCCESS;
        try {
            write(inventory, changes, true);
            if (!ref.set(next.copy()) || !ItemStack.matches(ref.get(), next) || !verify(inventory, changes, true)) {
                throw new IllegalStateException("Backend refused transfer");
            }
        } catch (RuntimeException failure) {
            boolean restored = false;
            try {
                write(inventory, changes, false);
                restored = ref.set(old.copy()) && ItemStack.matches(old, ref.get()) && verify(inventory, changes, false);
            } finally {
                session.failed(wearer, AccessoryCatalog.owner((next.isEmpty() ? old : next).getItem()), restored);
                sync(actor);
            }
            return BACKEND_FAILED;
        }
        session.committed(wearer, ref, !old.isEmpty() && !next.isEmpty());
        sync(actor);
        return SUCCESS;
    }

    // Plan all returns before mutating either inventory. Multiple removals may share a stack.
    private record Change(int index, ItemStack before, ItemStack after) {}
    private static boolean reserve(Inventory inventory, List<Change> changes, ItemStack item) {
        for (boolean empty : new boolean[]{false, true}) {
            for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
                int index = i;
                var planned = changes.stream().filter(c -> c.index == index).findFirst().orElse(null);
                var current = planned == null ? inventory.getItem(i) : planned.after;
                if (empty != current.isEmpty()) continue;
                if (!empty && (!ItemStack.isSameItemSameComponents(current, item)
                        || current.getCount() + item.getCount() > current.getMaxStackSize())) continue;
                if (planned != null) changes.remove(planned);
                changes.add(new Change(i, planned == null ? current.copy() : planned.before,
                        item.copyWithCount(item.getCount() + current.getCount())));
                return true;
            }
        }
        return false;
    }

    private static boolean verify(Inventory inventory, List<Change> changes, boolean after) {
        return changes.stream().allMatch(c -> ItemStack.matches(inventory.getItem(c.index), after ? c.after : c.before));
    }

    private static void write(Inventory inventory, List<Change> changes, boolean after) {
        for (var c : changes) inventory.setItem(c.index, (after ? c.after : c.before).copy());
    }

    private static void sync(ServerPlayer actor) {
        actor.getInventory().setChanged();
        actor.inventoryMenu.broadcastChanges();
    }

    @Override public AccessoryResult damage(LivingEntity entity, AccessoryEntry expected, int amount) {
        return session.execute(entity, null, Cause.BREAK, () -> {
            var ref = access(entity, expected.slot());
            if (ref == null) return INVALID_SLOT;
            var stack = ref.get();
            if (!expected.matches(stack)) return SOURCE_CHANGED;
            if (amount < 1 || !stack.isDamageableItem()) return INVALID_ITEM;
            if (!module.equals(AccessoryCatalog.owner(stack.getItem()))) return PERMISSION_DENIED;
            TrinketsApi.hurtAndBreakItemStack(stack, amount, entity, ref);
            session.observe(entity, ref, Cause.BREAK);
            return SUCCESS;
        });
    }

    @Override public AccessoryResult addSlotModifier(LivingEntity entity, Identifier id, Identifier source, int amount) {
        return amount < 1 ? INVALID_SLOT : resize(entity, id, source, amount);
    }

    @Override public AccessoryResult removeSlotModifier(LivingEntity entity, Identifier id, Identifier source) {
        return resize(entity, id, source, 0);
    }

    private record Return(TrinketSlotAccess ref, ItemStack stack) {}

    private AccessoryResult resize(LivingEntity entity, Identifier id, Identifier source, int amount) {
        if (!module.equals(source.getNamespace())) return PERMISSION_DENIED;
        return session.execute(entity, null, Cause.CAPACITY, () -> {
            var inv = inventory(entity, id);
            if (inv == null) return INVALID_SLOT;
            var key = source.withPrefix("accessory/");
            var old = inv.getSlotCountModifier(key);
            int size = inv.getContainerSize();
            int target = size - (old == null ? 0 : (int) old.amount()) + amount;
            if (target < 1 || target > SlotDefinition.MAX_CAPACITY) return INVALID_SLOT;
            if (target == size) return SUCCESS;

            var removed = new ArrayList<Return>();
            visit(inv, target, ref -> {
                if (!ref.get().isEmpty()) removed.add(new Return(ref, ref.get().copy()));
            });
            var player = entity instanceof ServerPlayer p ? p : null;
            var changes = new ArrayList<Change>();
            for (var entry : removed) {
                if (player == null) return INVENTORY_FULL;
                if (!TrinketSlotUtils.mayPickup(entry.ref, entry.stack.copy())) return session.denied(UNEQUIP_DENIED);
                if (!reserve(player.getInventory(), changes, entry.stack)) return INVENTORY_FULL;
            }
            if (removed.stream().anyMatch(r -> !ItemStack.matches(r.stack, r.ref.get()))
                    || player != null && !verify(player.getInventory(), changes, false)) return SOURCE_CHANGED;
            try {
                for (var entry : removed) {
                    if (!entry.ref.set(ItemStack.EMPTY) || !entry.ref.get().isEmpty()) {
                        throw new IllegalStateException("Failed to clear outgoing slot");
                    }
                }
                if (player != null) write(player.getInventory(), changes, true);
                setSize(inv, key, amount == 0 ? null : new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_VALUE));
                if (inv.getContainerSize() != target || player != null && !verify(player.getInventory(), changes, true)) {
                    throw new IllegalStateException("Unexpected capacity");
                }
            } catch (RuntimeException error) {
                boolean restored = false;
                try {
                    setSize(inv, key, old);
                    if (player != null) write(player.getInventory(), changes, false);
                    restored = inv.getContainerSize() == size && (player == null || verify(player.getInventory(), changes, false));
                    for (var entry : removed) {
                        restored &= entry.ref.set(entry.stack.copy()) && ItemStack.matches(entry.stack, entry.ref.get());
                    }
                } finally {
                    session.failed(entity, module, restored);
                    if (player != null) sync(player);
                }
                return BACKEND_FAILED;
            }
            for (var entry : removed) session.observe(entity, entry.ref, Cause.CAPACITY);
            if (player != null) sync(player);
            return SUCCESS;
        });
    }

    private static void setSize(TrinketInventory inv, Identifier id, AttributeModifier value) {
        if (value == null) inv.removeSlotCountModifier(id);
        else inv.addSlotCountModifier(value);
        inv.updateSlotCount();
    }
}
