package link.botwmcs.core.service.attribute;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import link.botwmcs.core.api.attribute.IAttributeRegistry;
import link.botwmcs.core.api.attribute.IAttributeService;
import link.botwmcs.core.net.CoreNetwork;
import link.botwmcs.core.service.CoreServices;
import link.botwmcs.core.util.CoreKeys;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * Attribute sync: full snapshots on login/respawn/dimension change, threshold-filtered deltas at
 * end of tick. Values below the sync threshold keep their dirty mark so slow regeneration
 * eventually syncs.
 */
public final class AttributeNetworking {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Last values sent per player; a missing entry forces a delta on the next flush. */
    private static final Map<UUID, Map<ResourceLocation, double[]>> SYNCED = new HashMap<>();

    private AttributeNetworking() {
    }

    public static void register() {
        CoreNetwork.registerPlayToClient(AttributeSyncPayload.TYPE, AttributeSyncPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    try {
                        Class.forName("link.botwmcs.core.service.attribute.client.AttributeClientAccess")
                                .getMethod("accept", AttributeSyncPayload.class).invoke(null, (Object) payload);
                    } catch (ReflectiveOperationException ex) {
                        LOGGER.error("{}Cannot apply attribute sync on client.", CoreKeys.LOG_PREFIX, ex);
                    }
                }));
    }

    public static void syncFull(ServerPlayer player) {
        List<AttributeSyncPayload.Entry> entries = snapshot(player);
        Map<ResourceLocation, double[]> shadow = new HashMap<>();
        for (AttributeSyncPayload.Entry entry : entries) {
            shadow.put(entry.id(), new double[]{entry.current(), entry.max()});
        }
        SYNCED.put(player.getUUID(), shadow);
        send(player, true, entries);
    }

    public static void forget(UUID playerId) {
        SYNCED.remove(playerId);
    }

    public static void flushDirty(MinecraftServer server, AttributeDirtyTracker tracker) {
        Map<UUID, Set<ResourceLocation>> drained = tracker.drain();
        if (drained.isEmpty()) {
            return;
        }
        IAttributeService service = CoreServices.get(IAttributeService.class);
        IAttributeRegistry registry = CoreServices.get(IAttributeRegistry.class);
        for (Map.Entry<UUID, Set<ResourceLocation>> item : drained.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(item.getKey());
            if (player == null) {
                SYNCED.remove(item.getKey());
                continue;
            }
            Map<ResourceLocation, double[]> shadow =
                    SYNCED.computeIfAbsent(item.getKey(), ignored -> new HashMap<>());
            List<AttributeSyncPayload.Entry> deltas = new ArrayList<>();
            for (ResourceLocation id : item.getValue()) {
                if (!registry.definitions().containsKey(id) || !visible(service, registry, player, id)) {
                    shadow.remove(id);
                    continue;
                }
                double current = service.getCurrent(player, id);
                double max = service.getMax(player, id);
                double threshold = registry.definition(id).syncThreshold();
                double[] last = shadow.get(id);
                if (last != null
                        && Math.abs(current - last[0]) < threshold
                        && Math.abs(max - last[1]) < threshold) {
                    tracker.retain(item.getKey(), id);
                    continue;
                }
                shadow.put(id, new double[]{current, max});
                deltas.add(new AttributeSyncPayload.Entry(id, service.isUnlocked(player, id), current, max));
            }
            send(player, false, deltas);
        }
    }

    private static List<AttributeSyncPayload.Entry> snapshot(ServerPlayer player) {
        IAttributeService service = CoreServices.get(IAttributeService.class);
        IAttributeRegistry registry = CoreServices.get(IAttributeRegistry.class);
        List<AttributeSyncPayload.Entry> entries = new ArrayList<>();
        for (ResourceLocation id : registry.definitions().keySet().stream().sorted().toList()) {
            if (!visible(service, registry, player, id)) {
                continue;
            }
            entries.add(new AttributeSyncPayload.Entry(id, service.isUnlocked(player, id),
                    service.getCurrent(player, id), service.getMax(player, id)));
        }
        return entries;
    }

    private static boolean visible(IAttributeService service, IAttributeRegistry registry,
            ServerPlayer player, ResourceLocation id) {
        var definition = registry.definitions().get(id);
        if (definition == null || !definition.synced()) {
            return false;
        }
        return !definition.hiddenUntilUnlocked() || service.isUnlocked(player, id);
    }

    private static void send(ServerPlayer player, boolean full, List<AttributeSyncPayload.Entry> entries) {
        if (player.connection == null || player.isFakePlayer()) {
            return;
        }
        for (AttributeSyncPayload payload : AttributeSyncPayload.split(full, entries)) {
            CoreNetwork.sendToPlayer(player, payload);
        }
    }
}
