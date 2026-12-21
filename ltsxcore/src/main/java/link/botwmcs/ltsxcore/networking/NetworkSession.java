package link.botwmcs.ltsxcore.networking;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.networking.ModuleNetworking;
import link.botwmcs.ltsxcore.api.networking.NetworkContext;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.api.networking.NetworkSendResult;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import static link.botwmcs.ltsxcore.api.networking.NetworkMessage.Direction.*;
import static link.botwmcs.ltsxcore.api.networking.NetworkSendResult.*;

/** 仅在本服线程分发。全局 Fabric 接收器不捕获本服玩家或模块对象。 */
public final class NetworkSession {
    private static final ScopedValue<Call> CALL = ScopedValue.newInstance();
    private record Actor(String moduleId, UUID id) implements ActionContext {
        public Source source() { return Source.PLAYER; }
        public Optional<UUID> playerId() { return Optional.of(id); }
        public Optional<GlobalPos> blockPosition() { return Optional.empty(); }
    }
    private record Call(Actor actor, ServerPlayer player, PermissionSession.Login login) {}

    /** 只承认本次同步分发、同一登录和玩家实例。 */
    public static @Nullable ServerPlayer activePlayer(ActionContext action, PermissionSession permissions) {
        if (!CALL.isBound()) return null;
        var call = CALL.get();
        return action == call.actor && permissions.login(call.player) == call.login ? call.player : null;
    }

    private static final class Peer {
        final PermissionSession.Login login;
        final UUID id = UUID.randomUUID();
        final Map<NetworkMessage<?>, Integer> counts = new IdentityHashMap<>();
        int received, sent;

        Peer(PermissionSession.Login login) { this.login = login; }

        boolean attempt(NetworkMessage<?> message) {
            int count = counts.getOrDefault(message, 0);
            if (count >= message.limits().perWindow()) return false;
            counts.put(message, count + 1);
            return true;
        }

        void reset() {
            counts.clear();
            received = sent = 0;
        }
    }

    private final UUID serverId;
    private final NetworkRegistry registry;
    private final NetworkMetrics metrics;
    private final Map<UUID, Peer> peers = new HashMap<>();
    private record Route<T>(BiFunction<ServerPlayer, T, String> owner, BiConsumer<NetworkContext, T> handler) {}
    private final Map<NetworkMessage<?>, Route<?>> handlers = new IdentityHashMap<>();
    private MinecraftServer server;
    private PermissionSession permissions;
    private Consumer<ServerGamePacketListenerImpl> onDisconnect;
    private View registering;
    private int ticks;
    private volatile boolean running;

    public NetworkSession(MinecraftServer server, UUID serverId, NetworkRegistry registry,
                          PermissionSession permissions, List<String> owners) {
        this.server = server;
        this.serverId = serverId;
        this.registry = registry;
        this.permissions = permissions;
        metrics = new NetworkMetrics(registry, owners);
    }

    public NetworkMetrics metrics() { return metrics; }

    public void onStart(String owner, Consumer<ModuleNetworking> callback) {
        checkThread();
        if (running || registering != null) throw new IllegalStateException("Not declaring network handlers");
        registering = new View(owner);
        try {
            callback.accept(registering);
        } finally {
            registering = null;
        }
    }

    public void start(Consumer<ServerGamePacketListenerImpl> onDisconnect) {
        for (var message : registry.messages()) {
            if (message.direction() == C2S && !handlers.containsKey(message)) {
                throw new IllegalStateException("Missing server receiver " + message.id());
            }
        }
        this.onDisconnect = onDisconnect;
        running = true;
    }

    private void checkThread() {
        if (server == null || !server.isSameThread()) throw new IllegalStateException("Network requires server thread");
    }

    void join(ServerGamePacketListenerImpl listener) {
        var login = permissions.join(listener);
        var old = peers.put(listener.player.getUUID(), new Peer(login));
        if (old != null) onDisconnect.accept(old.login.connection());
    }

    void disconnect(ServerGamePacketListenerImpl listener) {
        var id = listener.player.getUUID();
        var current = peers.get(id);
        if (current != null && current.login.connection() == listener) {
            peers.remove(id);
            permissions.disconnect(listener);
            onDisconnect.accept(listener);
        }
    }

    private @Nullable Peer peer(ServerPlayer player) {
        var login = permissions.login(player);
        if (login == null) return null;
        var peer = peers.get(player.getUUID());
        return peer != null && peer.login == login ? peer : null;
    }

    public boolean current(ServerPlayer player) {
        return running && peer(player) != null;
    }

    public UUID connectionId(ServerPlayer player) {
        return Objects.requireNonNull(peer(player)).id;
    }

    private final class View implements ModuleNetworking {
        private final String owner;
        View(String owner) { this.owner = owner; }

        private void requireOwner(NetworkMessage<?> message) {
            if (!owner.equals(message.id().getNamespace())) throw new IllegalArgumentException("Foreign channel");
        }

        @Override public <T> void receive(NetworkMessage<T> message, BiConsumer<NetworkContext, T> handler) {
            checkThread();
            if (registering != this) throw new IllegalStateException("Bind network handlers only in onStart");
            requireOwner(message);
            bind(message, (player, value) -> owner, handler);
        }

        @Override public <T> NetworkSendResult send(ServerPlayer player, NetworkMessage<T> message, T value) {
            requireOwner(message);
            return transmit(player, owner, message, message, () -> value);
        }
    }

    private <T> void bind(NetworkMessage<T> message, BiFunction<ServerPlayer, T, String> owner,
                          BiConsumer<NetworkContext, T> handler) {
        registry.require(message, C2S);
        var route = new Route<>(Objects.requireNonNull(owner), Objects.requireNonNull(handler));
        if (handlers.putIfAbsent(message, route) != null) {
            throw new IllegalArgumentException("Duplicate server receiver " + message.id());
        }
    }

    /** 共享通道由核心声明，按服务端记录归属。包内不能指定用于记账或授权的模块。 */
    public <T> void bindShared(NetworkMessage<T> message, BiFunction<ServerPlayer, T, String> owner,
                                BiConsumer<NetworkContext, T> handler) {
        checkThread();
        if (running || registering != null || !registry.shared().contains(message)) {
            throw new IllegalStateException("Not declaring shared channels");
        }
        bind(message, owner, handler);
    }

    public boolean supports(ServerPlayer player, NetworkMessage<?> message) {
        return current(player) && ServerPlayNetworking.canSend(player, message.id());
    }

    public <T> NetworkSendResult sendShared(ServerPlayer player, String owner, NetworkMessage<T> message,
                                            NetworkMessage<?> quota, Supplier<T> factory) {
        if (!registry.shared().contains(message) || !registry.shared().contains(quota)) {
            throw new IllegalArgumentException("Not a shared channel");
        }
        return transmit(player, owner, message, quota, factory);
    }

    private <T> NetworkSendResult transmit(ServerPlayer player, String owner, NetworkMessage<T> message,
                                           NetworkMessage<?> quota, Supplier<T> factory) {
        if (!running) return NOT_RUNNING;
        checkThread();
        registry.require(message, S2C);
        var count = metrics.traffic(owner, message);
        var peer = peer(player);
        if (peer == null) {
            count.reject();
            return DISCONNECTED;
        }
        if (!ServerPlayNetworking.canSend(player, message.id())) {
            count.reject();
            return UNSUPPORTED;
        }
        if (!peer.attempt(quota)) {
            count.limit();
            return RATE_LIMITED;
        }
        WirePayload payload;
        try {
            payload = WirePayload.encode(message, server.registryAccess(), factory.get());
        } catch (RuntimeException error) {
            count.reject();
            return INVALID_CONTENT;
        }
        if (!running || peer(player) != peer) {
            count.reject();
            return DISCONNECTED;
        }
        if (payload.bytes().length > 8 * 1024 * 1024 - peer.sent) {
            count.limit();
            return RATE_LIMITED;
        }
        peer.sent += payload.bytes().length;
        try {
            ServerPlayNetworking.send(player, payload);
            count.accept(payload.bytes().length);
            return SENT;
        } catch (RuntimeException error) {
            count.reject();
            return DISCONNECTED;
        }
    }

    <T> void receive(ServerPlayer player, NetworkMessage<T> message, WirePayload payload) {
        checkThread();
        var owner = message.id().getNamespace();
        var count = metrics.traffic(owner, message);
        var peer = peer(player);
        if (peer == null) {
            count.reject();
            return;
        }
        int size = payload.bytes().length;
        if (!peer.attempt(message) || size > 1024 * 1024 - peer.received) {
            count.limit();
            return;
        }
        peer.received += size;
        T value;
        try {
            value = payload.decode(message, server.registryAccess());
        } catch (RuntimeException error) {
            count.malformed();
            return;
        }
        if (!running || peer(player) != peer) {
            count.reject();
            return;
        }
        // 只有登记该消息实例时才能写入对应类型的处理器。
        @SuppressWarnings("unchecked")
        var route = (Route<T>) handlers.get(message);
        owner = route.owner.apply(player, value);
        count = metrics.traffic(owner, message);
        count.accept(size);
        var actor = new Actor(owner, player.getUUID());
        var context = new NetworkContext(player, serverId, peer.id, actor);
        try {
            ScopedValue.where(CALL, new Call(actor, player, peer.login)).run(() -> route.handler.accept(context, value));
        } catch (RuntimeException error) {
            count.reject();
            LoggerFactory.getLogger("ltsxcore/network").warn("Receiver {} failed with {}", message.id(),
                    error.getClass().getName());
        }
    }

    public void tick() {
        if (++ticks % 20 == 0) peers.values().forEach(Peer::reset);
    }

    public void close() {
        running = false;
        peers.clear();
        handlers.clear();
        onDisconnect = null;
        permissions = null;
        server = null;
    }
}
