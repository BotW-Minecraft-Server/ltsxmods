package link.botwmcs.ltsxcore.accessory;

import link.botwmcs.ltsxcore.api.accessory.AccessoryDefinition;
import link.botwmcs.ltsxcore.api.accessory.AccessoryRegistration;
import link.botwmcs.ltsxcore.api.accessory.AccessorySlots;
import link.botwmcs.ltsxcore.api.accessory.SlotDefinition;
import link.botwmcs.ltsxcore.api.accessory.SlotGroupDefinition;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/** Process declarations. Publish only after every reference has been validated. */
public final class AccessoryCatalog {
    private final Map<Identifier, SlotGroupDefinition> groups = new TreeMap<>();
    private final Map<Identifier, SlotDefinition> slots = new TreeMap<>();
    private final Map<Identifier, String> owners = new HashMap<>();
    private final Map<Item, AccessoryDefinition> items = new LinkedHashMap<>();
    private final Map<String, SlotDefinition> paths = new HashMap<>();
    private List<SlotDefinition> layout = List.of();

    public AccessoryRegistration declarations(String module, Runnable check, Function<String, IllegalStateException> reject) {
        return new AccessoryRegistration() {
            private void claim(Identifier id, boolean standard) {
                check.run();
                if (!standard && !module.equals(id.getNamespace())) throw reject.apply("Foreign accessory " + id);
                String previous = owners.putIfAbsent(id, module);
                if (previous != null) throw reject.apply("Duplicate accessory " + id + " owned by " + previous);
            }

            @Override public Identifier registerGroup(SlotGroupDefinition group) {
                claim(group.id(), AccessorySlots.GROUPS.contains(group.id()));
                groups.put(group.id(), group);
                return group.id();
            }

            @Override public Identifier registerSlot(SlotDefinition slot) {
                claim(slot.id(), AccessorySlots.STANDARD.containsKey(slot.id()));
                slots.put(slot.id(), slot);
                return slot.id();
            }

            @Override public void register(AccessoryDefinition definition) {
                check.run();
                Item item = definition.item();
                var id = BuiltInRegistries.ITEM.getKey(item);
                if (!module.equals(id.getNamespace()) || items.putIfAbsent(item, definition) != null) {
                    throw reject.apply("Foreign, unregistered or duplicate accessory item " + id);
                }
            }
        };
    }

    private void requireReference(String module, Identifier id, boolean exists) {
        if (!exists) throw new IllegalStateException(module + " missing accessory reference " + id);
        if (id.getNamespace().equals("ltsxcore") || module.equals(id.getNamespace())) return;
        var metadata = FabricLoader.getInstance().getModContainer(module).orElseThrow().getMetadata();
        if (metadata.getDependencies().stream().noneMatch(dep -> dep.getKind() == ModDependency.Kind.DEPENDS
                && dep.getModId().equals(id.getNamespace()))) {
            throw new IllegalStateException(module + " requires direct dependency for " + id);
        }
    }

    public void install(Set<String> nodes) {
        if (groups.isEmpty() && slots.isEmpty() && items.isEmpty()) return;
        for (var slot : slots.values()) {
            var group = slot.group();
            if (AccessorySlots.GROUPS.contains(group)) {
                groups.putIfAbsent(group, new SlotGroupDefinition(group, 0));
            }
            requireReference(owners.get(slot.id()), group, groups.containsKey(group));
            if (paths.putIfAbsent(path(slot), slot) != null) {
                throw new IllegalStateException("Duplicate backend slot " + slot.id());
            }
        }
        for (var item : items.values()) {
            var id = BuiltInRegistries.ITEM.getKey(item.item());
            for (var slot : item.slots()) requireReference(id.getNamespace(), slot, slots.containsKey(slot));
            if (item.permission() != null && !nodes.contains(item.permission())) {
                throw new IllegalStateException(id + " undeclared permission " + item.permission());
            }
        }
        layout = slots.values().stream().sorted(Comparator
                .comparingInt((SlotDefinition s) -> groups.get(s.group()).order())
                .thenComparing(SlotDefinition::group).thenComparingInt(SlotDefinition::order)
                .thenComparing(SlotDefinition::id)).toList();
        TrinketsBridge.install(this);
    }

    // Keep every backend key in one path segment, including nested resource IDs.
    static String key(Identifier id) {
        return "ltsx_" + id.getNamespace().length() + "_" + id.getNamespace() + "_" +
                id.getPath().replace("_", "__").replace("/", "_s");
    }

    static String path(SlotDefinition slot) { return key(slot.group()) + "/" + key(slot.id()); }
    Collection<SlotGroupDefinition> groups() { return groups.values(); }
    Collection<AccessoryDefinition> items() { return items.values(); }
    List<SlotDefinition> layout() { return layout; }
    SlotGroupDefinition group(Identifier id) { return groups.get(id); }
    SlotDefinition slot(Identifier id) { return slots.get(id); }
    SlotDefinition resolve(String path) { return paths.get(path); }
    AccessoryDefinition item(Item item) { return items.get(item); }
    String owner(Identifier slot) { return owners.get(slot); }
    static String owner(Item item) { return BuiltInRegistries.ITEM.getKey(item).getNamespace(); }
}
