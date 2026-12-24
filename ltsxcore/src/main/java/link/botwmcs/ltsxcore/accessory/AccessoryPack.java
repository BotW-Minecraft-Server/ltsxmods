package link.botwmcs.ltsxcore.accessory;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/** Read-only generated server data, identical on initial load and /reload. */
public final class AccessoryPack extends AbstractPackResources {
    private static volatile AccessoryPack current;
    private final Map<Identifier, IoSupplier<InputStream>> files = new TreeMap<>();

    static void install(AccessoryCatalog layout) { current = new AccessoryPack(layout); }

    /** Refuse a conflicting data pack during preparation, before Trinkets can rebuild live inventories. */
    public static void verifyAssignments(Map<String, Map<String, Set<String>>> assignments) {
        if (current == null) return;
        var layout = TrinketsBridge.catalog();
        for (var slot : layout.layout()) {
            var expected = new HashSet<String>();
            for (var entity : slot.entities()) expected.add(BuiltInRegistries.ENTITY_TYPE.getKey(entity).toString());
            var actual = new HashSet<String>();
            String group = AccessoryCatalog.key(slot.group());
            String key = AccessoryCatalog.key(slot.id());
            assignments.forEach((type, groups) -> {
                if (groups.getOrDefault(group, Set.of()).contains(key)) actual.add(type);
            });
            if (!actual.equals(expected)) {
                throw new IllegalStateException("Conflicting entity assignments for " + slot.id() + " by " + layout.owner(slot.id()));
            }
        }
    }

    public static List<PackResources> append(PackType type, List<PackResources> original) {
        var pack = current;
        if (pack == null || type != PackType.SERVER_DATA || original.contains(pack)) return original;
        var result = new ArrayList<>(original);
        result.add(pack);
        return result;
    }

    private AccessoryPack(AccessoryCatalog layout) {
        super(new PackLocationInfo("ltsxcore/accessories", Component.literal("LTSX Accessories"),
                PackSource.BUILT_IN, Optional.empty()));
        for (var group : layout.groups()) {
            var json = new JsonObject();
            json.addProperty("slot_id", group.anchor());
            json.addProperty("order", group.order());
            add("slots/" + AccessoryCatalog.key(group.id()) + "/group", json);
        }
        for (var slot : layout.layout()) {
            var path = AccessoryCatalog.path(slot);
            var json = new JsonObject();
            json.addProperty("replace", true);
            json.addProperty("order", slot.order());
            json.addProperty("amount", slot.capacity());
            json.addProperty("max_stack_size", 1);
            json.addProperty("cosmetic_slots", slot.cosmetic());
            json.addProperty("validator_predicates", TrinketsBridge.VALIDATOR.toString());
            json.addProperty("drop_rule", slot.dropRule().name());
            if (slot.icon() != null) json.addProperty("icon", slot.icon().toString());
            add("slots/" + path, json);

            var entities = new JsonArray();
            slot.entities().stream().map(BuiltInRegistries.ENTITY_TYPE::getKey).sorted()
                    .forEach(id -> entities.add(id.toString()));
            var slots = new JsonArray();
            slots.add(path);
            var binding = new JsonObject();
            binding.add("entities", entities);
            binding.add("slots", slots);
            add("entities/" + AccessoryCatalog.key(slot.id()), binding);
        }
    }

    private void add(String path, JsonObject json) {
        var bytes = json.toString().getBytes(StandardCharsets.UTF_8);
        files.put(Identifier.fromNamespaceAndPath("trinkets", path + ".json"), () -> new ByteArrayInputStream(bytes));
    }

    @Override public IoSupplier<InputStream> getRootResource(String... path) { return null; }
    @Override public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
        return type == PackType.SERVER_DATA ? files.get(id) : null;
    }
    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.SERVER_DATA ? Set.of("trinkets") : Set.of();
    }
    @Override public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        if (getNamespaces(type).contains(namespace)) files.forEach((id, stream) -> {
            if (path.isEmpty() || id.getPath().startsWith(path + "/")) output.accept(id, stream);
        });
    }
    @Override public void close() {}
}
