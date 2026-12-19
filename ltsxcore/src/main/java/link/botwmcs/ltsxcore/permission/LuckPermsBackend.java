package link.botwmcs.ltsxcore.permission;

import link.botwmcs.ltsxcore.api.permission.PermissionResult;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.context.ContextUpdateEvent;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.function.Consumer;

/** 仅在 SERVER_STARTED 后端就绪时创建。所有 LuckPerms 类型都留在此处。 */
public final class LuckPermsBackend implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/permission");

    private final LuckPerms api;
    private final EventSubscription<UserDataRecalculateEvent> users;
    private final EventSubscription<ContextUpdateEvent> contexts;
    private long lastWarning;

    /** Fabric 版 LP 5.5.85 在切换维度时会自行通知，切换游戏模式时需要补一次通知。 */
    public static void gameModeChanged(ServerPlayer player) {
        var server = player.level().getServer();
        if (!server.isSameThread() || server.getPlayerList().getPlayer(player.getUUID()) != player) return;
        try {
            LuckPermsProvider.get().getContextManager().signalContextUpdate(player);
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("Cannot update LuckPerms game mode context: {}", failure.getClass().getName());
        }
    }

    LuckPermsBackend(Consumer<UUID> refresh) {
        api = LuckPermsProvider.get();
        LOGGER.info("LuckPerms ready at SERVER_STARTED");
        if (refresh == null) {
            users = null;
            contexts = null;
            return;
        }
        var events = api.getEventBus();
        users = events.subscribe(UserDataRecalculateEvent.class, event -> refresh.accept(event.getUser().getUniqueId()));
        try {
            contexts = events.subscribe(ContextUpdateEvent.class, event ->
                    event.getSubject(ServerPlayer.class).ifPresent(player -> refresh.accept(player.getUUID())));
        } catch (RuntimeException | Error failure) {
            users.close();
            throw failure;
        }
    }

    PermissionResult check(UUID player, String node) {
        try {
            if (LuckPermsProvider.get() != api) return unavailable(node, "provider changed");
            var user = api.getUserManager().getUser(player);
            if (user == null) return unavailable(node, "user not loaded");
            var options = api.getContextManager().getQueryOptions(user);
            if (options.isEmpty()) return unavailable(node, "missing online query options");
            var permissions = user.getCachedData().getPermissionData(options.get());
            return switch (permissions.checkPermission(node)) {
                case TRUE -> PermissionResult.ALLOW;
                case FALSE -> PermissionResult.DENY;
                case UNDEFINED -> PermissionResult.UNDEFINED;
            };
        } catch (RuntimeException | LinkageError failure) {
            return unavailable(node, failure.getClass().getSimpleName());
        }
    }

    private PermissionResult unavailable(String node, String reason) {
        // 构树时同一来源会经过多级路径，后端故障不能变成每个节点一行日志。
        long now = System.nanoTime();
        if (lastWarning == 0 || now - lastWarning >= 10_000_000_000L) {
            LOGGER.warn("Permission check unavailable for {}: {}", node, reason);
            lastWarning = now;
        }
        return PermissionResult.AUTH_UNAVAILABLE;
    }

    @Override
    public void close() {
        if (users == null) return;
        try {
            users.close();
        } finally {
            contexts.close();
        }
    }
}
