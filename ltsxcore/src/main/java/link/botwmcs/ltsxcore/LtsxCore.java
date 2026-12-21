package link.botwmcs.ltsxcore;

import link.botwmcs.ltsxcore.chat.ServerChatSession;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake;
import link.botwmcs.ltsxcore.module.ModuleManager;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LtsxCore implements ModInitializer {
    public static final String MOD_ID = "ltsxcore";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static String releaseId;

    public static String releaseId() {
        if (releaseId == null) throw new IllegalStateException("LTSX core has not initialized");
        return releaseId;
    }

    @Override
    public void onInitialize() {
        var loader = FabricLoader.getInstance();
        var release = ReleaseManifest.load(loader);
        // 专服在生命周期回调开始前拒绝错版，避免未初始化的 LP 进入关闭流程。
        var expected = loader.getModContainer(MOD_ID).orElseThrow().getMetadata()
                .getCustomValue("ltsxcore:luckperms").getAsString();
        if (loader.getEnvironmentType() == EnvType.SERVER) {
            ReleaseManifest.requireVersion(loader, "luckperms", expected);
        }
        var modules = new ModuleManager(loader, release.moduleEntrypoints(), release.modVersions(), release.library());
        releaseId = release.releaseId();
        LOGGER.info("LTSX NEXT {} initialized on {}", releaseId, loader.getEnvironmentType());
        ReleaseHandshake.register(releaseId);
        ServerChatSession.register(modules);
        if (modules.hasCommands()) {
            CommandRegistrationCallback.EVENT.register(modules::registerCommands);
            // 26.1 重载时重建服务端命令树，但不会自动向已在线的玩家下发新树。
            ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
                if (success) server.getPlayerList().getPlayers().forEach(server.getCommands()::sendCommands);
            });
            ServerTickEvents.END_SERVER_TICK.register(server ->
                    modules.permissions(server, PermissionSession::flushCommands));
            ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, player, alive) ->
                    modules.permissions(player.level().getServer(), p -> p.refresh(player.getUUID())));
            ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) ->
                    modules.permissions(to.getServer(), p -> p.refresh(player.getUUID())));
        }

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (loader.getEnvironmentType() == EnvType.CLIENT) {
                ReleaseManifest.requireVersion(loader, "luckperms", expected);
            }
            modules.starting(server);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(modules::started);
        ServerTickEvents.END_SERVER_TICK.register(modules::tick);
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) ->
                modules.permissions(server, p -> p.join(listener)));
        // 断开事件可能来自 Netty。停服后 execute 可能就地执行，此时会话由停服流程清理。
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> server.execute(() -> {
            if (!server.isStopped()) {
                modules.permissions(server, p -> p.disconnect(listener));
                modules.chat(server, chat -> chat.disconnect(listener));
            }
        }));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            LOGGER.info("SERVER_STOPPING");
            modules.stopping(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            modules.stopped(server);
            LOGGER.info("SERVER_STOPPED");
        });
    }
}
