package link.botwmcs.core.service.attribute;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import link.botwmcs.core.api.attribute.AttributeRegistrar;
import link.botwmcs.core.api.attribute.IAttributeRegistry;
import link.botwmcs.core.api.attribute.IAttributeService;
import link.botwmcs.core.api.attribute.LTSXAttributes;
import link.botwmcs.core.config.CoreConfig;
import link.botwmcs.core.data.CoreData;
import link.botwmcs.core.service.CoreServices;
import link.botwmcs.core.util.CoreKeys;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Core-owned attribute subsystem bootstrap and lifecycle wiring. Bootstrapped before module
 * discovery so modules can register attributes during onRegister; frozen at first server start.
 */
public final class AttributeFeature {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AttributeRegistryImpl REGISTRY = new AttributeRegistryImpl();
    private static final Map<UUID, PlayerAttributeContainer> CONTAINERS = new ConcurrentHashMap<>();
    private static final AttributeDirtyTracker DIRTY = new AttributeDirtyTracker();
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static volatile AttributeServiceImpl service;

    private AttributeFeature() {
    }

    public static void bootstrap(IEventBus modBus, IEventBus neoForgeBus) {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        REGISTRY.registerBuiltins();
        registerDebugAttribute();
        CoreServices.register(IAttributeRegistry.class, REGISTRY);
        CoreServices.register(AttributeRegistrar.class, REGISTRY);

        AttributeServiceImpl impl = new AttributeServiceImpl(REGISTRY, DIRTY);
        service = impl;
        CoreServices.register(IAttributeService.class, impl);
        LTSXAttributes.install(REGISTRY, REGISTRY, impl);
        AttributeNetworking.register();

        neoForgeBus.addListener(AttributeFeature::onServerStarting);
        neoForgeBus.addListener(AttributeFeature::onPlayerLoggedIn);
        neoForgeBus.addListener(AttributeFeature::onPlayerLoggedOut);
        neoForgeBus.addListener(AttributeFeature::onPlayerClone);
        neoForgeBus.addListener(AttributeFeature::onPlayerRespawn);
        neoForgeBus.addListener(AttributeFeature::onPlayerChangedDimension);
        neoForgeBus.addListener(AttributeFeature::onServerTick);
        LOGGER.info("{}Attribute subsystem ready.", CoreKeys.LOG_PREFIX);
    }

    static AttributeRegistryImpl registry() {
        return REGISTRY;
    }

    static PlayerAttributeContainer container(ServerPlayer player) {
        return CONTAINERS.computeIfAbsent(player.getUUID(), ignored -> PlayerAttributeContainer.load(player));
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        AttributeServiceImpl impl = service;
        if (impl != null) {
            impl.tickRegeneration(event.getServer());
        }
        AttributeNetworking.flushDirty(event.getServer(), DIRTY);
    }

    private static void onServerStarting(ServerStartingEvent event) {
        REGISTRY.freeze();
    }

    /** Debug-only attribute for end-to-end verification; see the attribute plan, section 12 (AT6). */
    private static void registerDebugAttribute() {
        if (!CoreConfig.enableDebug()) {
            return;
        }
        REGISTRY.register(ResourceLocation.parse("ltsxcore:debug_energy"), config -> {
            config.baseMax(100);
            config.regeneration(2.0 / 60);
            config.hiddenUntilUnlocked(true);
            config.displayName(Component.literal("Debug Energy"));
            config.displayColor(0xFF55FF55);
        });
        LOGGER.info("{}Registered debug attribute ltsxcore:debug_energy.", CoreKeys.LOG_PREFIX);
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CONTAINERS.put(player.getUUID(), PlayerAttributeContainer.load(player));
            AttributeNetworking.syncFull(player);
        }
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CONTAINERS.remove(player.getUUID());
            DIRTY.clear(player.getUUID());
            AttributeNetworking.forget(player.getUUID());
        }
    }

    private static void onPlayerClone(PlayerEvent.Clone event) {
        CoreData.putPlayerTag(event.getEntity(), PlayerAttributeContainer.KEY,
                CoreData.getPlayerTag(event.getOriginal(), PlayerAttributeContainer.KEY).copy());
        CONTAINERS.remove(event.getEntity().getUUID());
    }

    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PlayerAttributeContainer container = PlayerAttributeContainer.load(player);
        CONTAINERS.put(player.getUUID(), container);
        AttributeServiceImpl impl = service;
        if (impl != null) {
            impl.applyRespawnPolicies(player, container);
        }
        AttributeNetworking.syncFull(player);
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AttributeNetworking.syncFull(player);
        }
    }
}
