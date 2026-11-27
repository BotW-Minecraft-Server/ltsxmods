package link.botwmcs.core.service.attribute;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * Per-tick dirty marks of changed attributes, drained once per server tick for delta sync.
 * Marks retained when the value delta stays below the sync threshold keep accumulating.
 */
public final class AttributeDirtyTracker {
    private final Map<UUID, Set<ResourceLocation>> dirty = new HashMap<>();

    public void mark(UUID playerId, ResourceLocation id) {
        dirty.computeIfAbsent(playerId, ignored -> new HashSet<>()).add(id);
    }

    public void retain(UUID playerId, ResourceLocation id) {
        mark(playerId, id);
    }

    public void clear(UUID playerId) {
        dirty.remove(playerId);
    }

    /** Swaps out and returns all current marks. */
    public Map<UUID, Set<ResourceLocation>> drain() {
        if (dirty.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Set<ResourceLocation>> drained = new HashMap<>();
        for (Map.Entry<UUID, Set<ResourceLocation>> entry : dirty.entrySet()) {
            drained.put(entry.getKey(), Set.copyOf(entry.getValue()));
        }
        dirty.clear();
        return drained;
    }
}
