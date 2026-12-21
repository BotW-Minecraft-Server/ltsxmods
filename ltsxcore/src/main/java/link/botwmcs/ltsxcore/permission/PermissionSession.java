package link.botwmcs.ltsxcore.permission;

import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.command.CommandPolicy;
import link.botwmcs.ltsxcore.api.permission.LtsxPerm;
import link.botwmcs.ltsxcore.api.permission.PermissionResult;
import link.botwmcs.ltsxcore.command.CommandOrigin;
import link.botwmcs.ltsxcore.networking.NetworkSession;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 每次开服独立持有连接和 LP 订阅。只有待刷新集合接受异步事件。 */
public final class PermissionSession implements AutoCloseable {
    public record Login(ServerGamePacketListenerImpl connection) {}
    public enum Check { VISIBILITY, OPERATION }

    private final Set<String> nodes;
    private final boolean hasCommands;
    private final Map<UUID, Login> logins = new HashMap<>();
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private final long[][] counts = new long[Check.values().length][PermissionResult.Status.values().length];
    private MinecraftServer server;
    private LuckPermsBackend backend;
    private boolean running;

    public PermissionSession(MinecraftServer server, Set<String> nodes, boolean hasCommands) {
        this.server = server;
        this.nodes = nodes;
        this.hasCommands = hasCommands;
        this.backend = new LuckPermsBackend(hasCommands ? pending::add : null);
    }

    public void start() {
        running = true;
    }

    public boolean activeOn(MinecraftServer expected) {
        return expected != null && expected.isSameThread() && running && server == expected;
    }

    public Login join(ServerGamePacketListenerImpl connection) {
        var id = connection.player.getUUID();
        var login = new Login(connection);
        logins.put(id, login);
        if (hasCommands) pending.add(id);
        return login;
    }

    public void disconnect(ServerGamePacketListenerImpl connection) {
        var id = connection.player.getUUID();
        var login = logins.get(id);
        if (login != null && login.connection() == connection) {
            logins.remove(id);
            pending.remove(id);
        }
    }

    public void refresh(UUID playerId) {
        pending.add(playerId);
    }

    // 首次下发命令树可能早于 PlayerList 更新。登录、重生和 LP 事件都合并到服务器 tick 末尾。
    public void flushCommands() {
        if (!running || pending.isEmpty()) return;
        for (var id : Set.copyOf(pending)) {
            pending.remove(id);
            var player = server.getPlayerList().getPlayer(id);
            if (login(player) != null) server.getCommands().sendCommands(player);
        }
    }

    /** 新加入总会产生新的身份对象。校验时还要确认连接和当前玩家实例仍然彼此对应。 */
    public Login login(ServerPlayer player) {
        var current = server;
        if (player == null || !activeOn(current)) return null;
        var id = player.getUUID();
        var login = logins.get(id);
        if (login == null || player.connection != login.connection()
                || login.connection().player != player || !login.connection().isAcceptingMessages()
                || current.getPlayerList().getPlayer(id) != player) return null;
        return login;
    }

    /** 命令策略在最外层统计一次判定，玩家节点查询不再重复计数。 */
    public PermissionResult evaluatePlayer(ServerPlayer player, String node) {
        if (login(player) == null) return PermissionResult.INVALID_ACTOR;
        if (!nodes.contains(node)) return PermissionResult.DENY;
        return backend.check(player.getUUID(), node);
    }

    public PermissionResult recordDecision(Check check, PermissionResult result) {
        if (result != PermissionResult.INVALID_ACTOR && activeOn(server)) {
            var row = counts[check.ordinal()];
            int index = result.status().ordinal();
            if (row[index] < Long.MAX_VALUE) row[index]++;
        }
        return result;
    }

    public long decisions(Check check, PermissionResult.Status status) {
        return counts[check.ordinal()][status.ordinal()];
    }

    public LtsxPerm forModule(String moduleId) {
        return new LtsxPerm() {
            @Override
            public void register(String node, String description) {
                throw new IllegalStateException(moduleId + ": cannot register permissions at runtime");
            }

            private void requireNode(String node) {
                if (node == null || !nodes.contains(node)) {
                    throw new IllegalArgumentException(moduleId + ": undeclared permission at runtime: " + node);
                }
                if (!running && backend != null) {
                    throw new IllegalStateException(moduleId + ": cannot check permissions during startup");
                }
            }

            @Override
            public PermissionResult check(ServerPlayer player, String node) {
                requireNode(node);
                return recordDecision(Check.OPERATION, evaluatePlayer(player, node));
            }

            @Override
            public PermissionResult check(ActionContext action, String node) {
                var sender = NetworkSession.activePlayer(action, PermissionSession.this);
                return check(sender != null ? sender : CommandOrigin.activePlayer(action, PermissionSession.this), node);
            }

            @Override
            public PermissionResult checkPolicy(ActionContext action, CommandPolicy policy) {
                policy.playerNode().ifPresent(this::requireNode);
                var sender = NetworkSession.activePlayer(action, PermissionSession.this);
                if (sender != null) {
                    return recordDecision(Check.OPERATION, policy.playerNode()
                            .map(node -> evaluatePlayer(sender, node)).orElse(PermissionResult.DENY));
                }
                return recordDecision(Check.OPERATION, CommandOrigin.checkPolicy(action, policy, PermissionSession.this));
            }
        };
    }

    @Override
    public void close() {
        running = false;
        logins.clear();
        var current = backend;
        backend = null;
        server = null;
        if (current != null) {
            try {
                current.close();
            } catch (RuntimeException | LinkageError failure) {
                LoggerFactory.getLogger("ltsxcore/permission").warn("Cannot close LP subscriptions: {}",
                        failure.getClass().getName());
            }
        }
        pending.clear();
    }
}
