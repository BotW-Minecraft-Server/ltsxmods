package link.botwmcs.core.service.attribute.client;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import link.botwmcs.core.service.attribute.AttributeSyncPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client-side attribute cache fed by {@link AttributeSyncPayload}; read by HUD and UI modules.
 * Loaded reflectively from the payload handler, so dedicated servers never touch this class.
 */
public final class AttributeClientAccess {
    private static final Map<ResourceLocation, ClientAttribute> CACHE = new ConcurrentHashMap<>();

    public record ClientAttribute(ResourceLocation id, boolean unlocked, double current, double max) {
    }

    private AttributeClientAccess() {
    }

    public static void accept(AttributeSyncPayload payload) {
        for (AttributeSyncPayload.Entry entry : payload.entries()) {
            CACHE.put(entry.id(), new ClientAttribute(entry.id(), entry.unlocked(),
                    entry.current(), entry.max()));
        }
    }

    public static Optional<ClientAttribute> get(ResourceLocation id) {
        return Optional.ofNullable(CACHE.get(id));
    }

    public static Map<ResourceLocation, ClientAttribute> all() {
        return Map.copyOf(CACHE);
    }

    public static void reset() {
        CACHE.clear();
    }
}
