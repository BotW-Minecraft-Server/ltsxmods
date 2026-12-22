package link.botwmcs.ltsxcore.chat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import link.botwmcs.ltsxcore.api.chat.ChatDeliveryStatus;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.api.chat.ChatSendResult;
import link.botwmcs.ltsxcore.api.chat.ChatSendResult.Failure;
import link.botwmcs.ltsxcore.api.chat.ModuleChat;
import link.botwmcs.ltsxcore.api.networking.NetworkContext;
import link.botwmcs.ltsxcore.chat.network.ChatCodecs;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads.Status;
import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.networking.NetworkSendResult;
import link.botwmcs.ltsxcore.networking.NetworkSession;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 本服的定向聊天。所有索引和模块回调均限所属服务器线程。 */
public final class ServerChatSession {
    private static final Logger LOG = LoggerFactory.getLogger("ltsxcore/chat");
    private static final int MAX_ACTIVE = 100, ACK_TICKS = 600, IDLE_TICKS = 12000;
    private final Map<String, ModuleChatImpl> modules = new HashMap<>();
    private final Map<UUID, Peer> peers = new HashMap<>();
    private final NetworkSession network;
    private MinecraftServer server;
    private boolean running;
    private long ticks;

    public ServerChatSession(MinecraftServer server, NetworkSession network) {
        this.server = server;
        this.network = network;
    }

    public void bind() {
        network.bindShared(ChatPayloads.STATUS, (player, packet) -> owner(player, packet.id()),
                (ctx, packet) -> status(ctx.player(), packet));
        network.bindShared(ChatPayloads.ACTION, (player, packet) -> owner(player, packet.id()),
                this::action);
    }

    /** 归属来自服务端的消息记录，未知 ID 不能向任意模块记账。 */
    private String owner(ServerPlayer player, ChatMessageId id) {
        var peer = sender(player);
        var entry = peer == null ? null : peer.messages.get(id);
        return entry == null ? LtsxCore.MOD_ID : entry.moduleId();
    }

    public void onStart(String id, Consumer<ModuleChat> start) {
        var module = new ModuleChatImpl(this, id);
        if (modules.putIfAbsent(id, module) != null) throw new IllegalStateException("Duplicate chat owner " + id);
        try {
            start.accept(module);
        } finally {
            module.freeze();
        }
    }

    public void start() { running = true; }
    ModuleChatImpl module(String owner) { return modules.get(owner); }
    RegistryAccess registries() { return server.registryAccess(); }

    void checkThread() {
        if (server == null || !server.isSameThread()) throw new IllegalStateException("Chat requires its server thread");
    }

    private boolean current(ServerPlayer player) {
        return network.current(player);
    }

    private final class Peer {
        final ServerGamePacketListenerImpl listener;
        final UUID connectionId;
        final LinkedHashMap<ChatMessageId, SentChatEntry> messages = new LinkedHashMap<>();
        long sequence;

        Peer(ServerGamePacketListenerImpl listener) {
            this.listener = listener;
            connectionId = network.connectionId(listener.player);
        }

        void close() {
            messages.values().forEach(entry -> entry.finish(ChatDeliveryStatus.DISCONNECTED));
            messages.clear();
        }

        boolean notifyRemoval(SentChatEntry entry) {
            return network.sendShared(listener.player, entry.moduleId(), ChatPayloads.REMOVE, ChatPayloads.REMOVE,
                    () -> new ChatPayloads.Remove(entry.id(), entry.revision() + 1)) == NetworkSendResult.SENT;
        }

        void retire(SentChatEntry entry, ChatDeliveryStatus terminal, boolean notify) {
            if (!messages.remove(entry.id(), entry)) return;
            entry.finish(terminal);
            if (notify) notifyRemoval(entry);
        }
    }

    ChatSendResult send(String owner, ServerPlayer player, Supplier<ChatCodecs.Content> factory) {
        if (!running) return Failure.NOT_RUNNING;
        checkThread();
        if (!current(player)) return Failure.DISCONNECTED;
        if (!network.supports(player, ChatPayloads.REPLACE) || !network.supports(player, ChatPayloads.REMOVE)) {
            return Failure.UNSUPPORTED;
        }
        UUID recipient = player.getUUID();
        var peer = peers.get(recipient);
        if (peer == null || peer.listener != player.connection) {
            if (peer != null) peer.close();
            peer = new Peer(player.connection);
            peers.put(recipient, peer);
        }
        var target = peer;
        var prepared = new Prepared();
        var result = network.sendShared(player, owner, ChatPayloads.ADD, ChatPayloads.ADD, () -> {
            byte[] body = prepared.encode(factory);
            // 卡片编码可能重入投递，按实际交给网络层的顺序分配序号。
            prepared.id = new ChatMessageId(target.connectionId, ++target.sequence);
            return new ChatPayloads.Add(prepared.id, owner, body);
        });
        if (result != NetworkSendResult.SENT) return switch (result) {
            case NOT_RUNNING -> Failure.NOT_RUNNING;
            case UNSUPPORTED -> Failure.UNSUPPORTED;
            case RATE_LIMITED -> Failure.RATE_LIMITED;
            case INVALID_CONTENT -> Failure.INVALID_CONTENT;
            default -> Failure.DISCONNECTED;
        };
        if (peer.messages.size() >= MAX_ACTIVE) {
            peer.retire(peer.messages.firstEntry().getValue(), ChatDeliveryStatus.EXPIRED, true);
        }
        var entry = new SentChatEntry(this, prepared.id, owner, recipient);
        entry.sent(prepared.content, ticks + ACK_TICKS);
        peer.messages.put(prepared.id, entry);
        return new ChatSendResult.Sent(entry);
    }

    private final class Prepared {
        private ChatCodecs.Content content;
        private ChatMessageId id;

        byte[] encode(Supplier<ChatCodecs.Content> factory) {
            content = factory.get();
            return ChatCodecs.encodeBody(registries(), content);
        }
    }

    private @Nullable Peer active(SentChatEntry entry) {
        checkThread();
        var peer = peers.get(entry.recipient());
        if (!running || peer == null || peer.messages.get(entry.id()) != entry) return null;
        if (!current(peer.listener.player) || peer.listener.player.connection != peer.listener) {
            disconnect(peer.listener);
            return null;
        }
        return peer;
    }

    boolean replace(SentChatEntry entry, Supplier<ChatCodecs.Content> factory) {
        var peer = active(entry);
        if (peer == null) return false;
        long revision = entry.revision();
        var prepared = new Prepared();
        var result = network.sendShared(peer.listener.player, entry.moduleId(), ChatPayloads.REPLACE, ChatPayloads.ADD, () -> {
            var body = prepared.encode(factory);
            if (revision != entry.revision() || active(entry) != peer) throw new IllegalStateException("Stale edit");
            return new ChatPayloads.Replace(entry.id(), revision + 1, body);
        });
        if (result != NetworkSendResult.SENT) return false;
        entry.sent(prepared.content, ticks + ACK_TICKS);
        return true;
    }

    boolean remove(SentChatEntry entry) {
        var peer = active(entry);
        if (peer == null) return false;
        if (!peer.notifyRemoval(entry)) return false;
        peer.retire(entry, ChatDeliveryStatus.REMOVED, false);
        return true;
    }

    private @Nullable Peer sender(ServerPlayer player) {
        var peer = peers.get(player.getUUID());
        return peer != null && peer.listener == player.connection && current(player) ? peer : null;
    }

    private void status(ServerPlayer player, Status packet) {
        var peer = sender(player);
        if (peer == null) return;
        var entry = peer.messages.get(packet.id());
        if (entry == null || entry.revision() != packet.revision()) return;
        switch (packet.result()) {
            case Status.DISPLAYED -> {
                if (entry.status != ChatDeliveryStatus.PENDING) return;
                entry.status = ChatDeliveryStatus.DISPLAYED;
                entry.deadline = ticks + IDLE_TICKS;
            }
            case Status.REJECTED -> peer.retire(entry, ChatDeliveryStatus.REJECTED, false);
            case Status.EXPIRED -> peer.retire(entry, ChatDeliveryStatus.EXPIRED, false);
        }
    }

    private void action(NetworkContext context, ChatPayloads.Action packet) {
        var player = context.player();
        var peer = sender(player);
        if (peer == null) return;
        var entry = peer.messages.get(packet.id());
        if (entry == null || entry.status != ChatDeliveryStatus.DISPLAYED || entry.card == null
                || entry.revision() != packet.revision() || entry.consumed) return;
        try {
            module(entry.moduleId()).invoke(context, entry, entry.card, packet.data());
        } catch (RuntimeException failure) {
            LOG.warn("Card action for {} failed with {}", entry.moduleId(), failure.getClass().getName());
        }
    }

    public void disconnect(ServerGamePacketListenerImpl listener) {
        var peer = peers.get(listener.player.getUUID());
        if (peer != null && peer.listener == listener) {
            peers.remove(listener.player.getUUID());
            peer.close();
        }
    }

    public void tick() {
        if (++ticks % 20 != 0) return;
        var iterator = peers.values().iterator();
        while (iterator.hasNext()) {
            var peer = iterator.next();
            if (peer.listener.player.connection != peer.listener || !current(peer.listener.player)) {
                iterator.remove();
                peer.close();
                continue;
            }
            var messages = peer.messages.values().iterator();
            while (messages.hasNext()) {
                var entry = messages.next();
                if (ticks < entry.deadline) continue;
                messages.remove();
                entry.finish(ChatDeliveryStatus.EXPIRED);
                peer.notifyRemoval(entry);
            }
        }
    }

    public void close() {
        running = false;
        peers.values().forEach(Peer::close);
        peers.clear();
        modules.values().forEach(ModuleChatImpl::close);
        modules.clear();
        server = null;
    }
}
