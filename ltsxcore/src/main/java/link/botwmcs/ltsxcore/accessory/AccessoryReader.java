package link.botwmcs.ltsxcore.accessory;

import eu.pb4.trinkets.api.TrinketInventory;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketsApi;
import link.botwmcs.ltsxcore.api.accessory.AccessoryEntry;
import link.botwmcs.ltsxcore.api.accessory.AccessorySlot;
import link.botwmcs.ltsxcore.api.accessory.AccessoryView;
import link.botwmcs.ltsxcore.api.accessory.SlotDefinition;
import link.botwmcs.ltsxcore.api.accessory.SlotGroupDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** Both sides read the backend's live inventory. No writable access escapes this package. */
public abstract class AccessoryReader implements AccessoryView {
    private final AccessoryCatalog catalog;

    protected AccessoryReader() { this(TrinketsBridge.catalog()); }
    AccessoryReader(AccessoryCatalog catalog) { this.catalog = catalog; }
    protected abstract void validate(LivingEntity entity);

    final TrinketInventory inventory(LivingEntity entity, Identifier id) {
        var slot = catalog.slot(id);
        return slot == null || !slot.entities().contains(entity.getType()) ? null
                : TrinketsApi.getAttachment(entity).getInventory(AccessoryCatalog.path(slot));
    }

    final TrinketSlotAccess access(LivingEntity entity, AccessorySlot target) {
        var inv = inventory(entity, target.id());
        if (inv == null || target.index() >= inv.getContainerSize()) return null;
        return target.cosmetic() ? inv.getCosmeticSlotAccess(target.index()) : inv.getSlotAccess(target.index());
    }

    @Override public List<SlotGroupDefinition> groups(LivingEntity entity) {
        return slots(entity).stream().map(s -> catalog.group(s.group())).distinct().toList();
    }

    @Override public List<SlotDefinition> slots(LivingEntity entity) {
        validate(entity);
        return catalog.layout().stream().filter(s -> inventory(entity, s.id()) != null).toList();
    }

    @Override public int capacity(LivingEntity entity, Identifier slot) {
        validate(entity);
        var inv = inventory(entity, slot);
        return inv == null ? 0 : inv.getContainerSize();
    }

    @Override public Optional<AccessoryEntry> find(LivingEntity entity, AccessorySlot slot) {
        validate(entity);
        return Optional.ofNullable(access(entity, slot)).map(ref -> snapshot(slot, ref));
    }

    private static AccessoryEntry snapshot(AccessorySlot slot, TrinketSlotAccess ref) {
        boolean present = !ref.get().isEmpty();
        boolean visible = present && ref.isVisible() && (ref.cosmetic() || !ref.inventory().hasCosmeticItems()
                || ref.inventory().getCosmeticItem(ref.index()).isEmpty());
        return new AccessoryEntry(slot, ref.get(), present && ref.canApplyEffects(), visible);
    }

    @Override public List<AccessoryEntry> equipped(LivingEntity entity) {
        var entries = new ArrayList<AccessoryEntry>();
        for (var s : slots(entity)) {
            var inv = inventory(entity, s.id());
            visit(inv, 0, ref -> {
                if (!ref.get().isEmpty()) {
                    entries.add(snapshot(new AccessorySlot(s.id(), ref.index(), ref.cosmetic()), ref));
                }
            });
        }
        return List.copyOf(entries);
    }

    static void visit(TrinketInventory inv, int from, Consumer<TrinketSlotAccess> visitor) {
        for (int i = from; i < inv.getContainerSize(); i++) {
            visitor.accept(inv.getSlotAccess(i));
            if (inv.hasCosmeticItems()) visitor.accept(inv.getCosmeticSlotAccess(i));
        }
    }
}
