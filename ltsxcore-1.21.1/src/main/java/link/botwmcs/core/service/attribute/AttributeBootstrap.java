package link.botwmcs.core.service.attribute;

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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Attribute subsystem bootstrap and lifecycle wiring, mirroring FizzyBootstrap: bootstrapped before
 * module discovery so modules can register during onRegister; definitions frozen at first server start.
 */
public final class AttributeBootstrap {
    private static final AttributeServiceImpl SERVICE = new AttributeServiceImpl();
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean(false);

    private AttributeBootstrap() {
    }

    public static void bootstrap(Logger logger, IEventBus modBus) {
        if (!BOOTSTRAPPED.compareAndSet(false, true)) {
            return;
        }
        SERVICE.registry().registerBuiltins();
        registerDebugAttribute(logger);
        CoreServices.register(IAttributeRegistry.class, SERVICE.registry());
        CoreServices.register(AttributeRegistrar.class, SERVICE.registry());
        CoreServices.register(IAttributeService.class, SERVICE);
        LTSXAttributes.install(SERVICE.registry(), SERVICE.registry(), SERVICE);
        AttributeNetworking.register();

        final IEventBus neoForgeBus = NeoForge.EVENT_BUS;
        neoForgeBus.addListener(AttributeBootstrap::onServerStarting);
        neoForgeBus.addListener(AttributeBootstrap::onPlayerLoggedIn);
        neoForgeBus.addListener(AttributeBootstrap::onPlayerLoggedOut);
        neoForgeBus.addListener(AttributeBootstrap::onPlayerClone);
        neoForgeBus.addListener(AttributeBootstrap::onPlayerRespawn);
        neoForgeBus.addListener(AttributeBootstrap::onPlayerChangedDimension);
        neoForgeBus.addListener(AttributeBootstrap::onServerTick);
        neoForgeBus.addListener(AttributeBootstrap::onServerStopped);
        logger.info("{}Attribute subsystem ready.", CoreKeys.LOG_PREFIX);
    }

    private static void onServerStarting(ServerStartingEvent event) {
        SERVICE.registry().freeze();
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AttributeNetworking.syncFull(player);
        }
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SERVICE.remove(player);
            AttributeNetworking.forget(player.getUUID());
        }
    }

    private static void onPlayerClone(PlayerEvent.Clone event) {
        CoreData.putPlayerTag(event.getEntity(), PlayerAttributeContainer.KEY,
                CoreData.getPlayerTag(event.getOriginal(), PlayerAttributeContainer.KEY).copy());
    }

    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SERVICE.reloadPlayer(player);
            SERVICE.applyRespawnPolicies(player);
            AttributeNetworking.syncFull(player);
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AttributeNetworking.syncFull(player);
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        SERVICE.tick(event.getServer());
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        SERVICE.stop();
    }

    /** Debug-only attribute for end-to-end verification; see the attribute plan, section 12 (AT6). */
    private static void registerDebugAttribute(Logger logger) {
        if (!CoreConfig.enableDebug()) {
            return;
        }
        SERVICE.registry().register(ResourceLocation.parse("ltsxcore:debug_energy"), config -> {
            config.baseMax(100);
            config.regeneration(2.0 / 60);
            config.hiddenUntilUnlocked(true);
            config.displayName(Component.literal("Debug Energy"));
            config.displayColor(0xFF55FF55);
        });
        logger.info("{}Registered debug attribute ltsxcore:debug_energy.", CoreKeys.LOG_PREFIX);
    }
}
