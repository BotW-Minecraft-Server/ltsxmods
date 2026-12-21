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
import link.botwmcs.ltsxcore.chat.network.ChatCodecs;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads.Status;
import link.botwmcs.ltsxcore.module.ModuleManager;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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
    private MinecraftServer server;
    private boolean running;
    private long ticks;

    public ServerChatSession(MinecraftServer server) {
        this.server = server;
    }

    public static void register(ModuleManager modules) {
        ChatPayloads.register();
        if (!ServerPlayNetworking.registerGlobalReceiver(Status.TYPE, (packet, context) ->
                modules.chat(context.server(), chat -> chat.status(context.player(), packet)))
                || !ServerPlayNetworking.registerGlobalReceiver(ChatPayloads.Action.TYPE, (packet, context) ->
                modules.chat(context.server(), chat -> chat.action(context.player(), packet)))) {
            throw new IllegalStateException("Duplicate LTSX chat receiver");
        }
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
        return server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.connection != null && player.connection.player == player && player.connection.isAcceptingMessages();
    }

    private static final class Peer {
        final ServerGamePacketListenerImpl listener;
        final UUID connectionId = UUID.randomUUID();
        final LinkedHashMap<ChatMessageId, SentChatEntry> messages = new LinkedHashMap<>();
        long sequence;
        int sends, actions, reports;

        Peer(ServerGamePacketListenerImpl listener) { this.listener = listener; }

        void close() {
            messages.values().forEach(entry -> entry.finish(ChatDeliveryStatus.DISCONNECTED));
            messages.clear();
        }

        boolean transmit(CustomPacketPayload payload) {
            try {
                ServerPlayNetworking.send(listener.player, payload);
                return true;
            } catch (RuntimeException failure) {
                LOG.warn("Chat send failed with {}", failure.getClass().getName());
                return false;
            }
        }

        void retire(SentChatEntry entry, ChatDeliveryStatus terminal, boolean notify) {
            if (!messages.remove(entry.id(), entry)) return;
            entry.finish(terminal);
            if (notify) transmit(new ChatPayloads.Remove(entry.id(), entry.revision() + 1));
        }
    }

    ChatSendResult send(String owner, ServerPlayer player, Supplier<ChatCodecs.Content> factory) {
        if (!running) return Failure.NOT_RUNNING;
        checkThread();
        if (!current(player)) return Failure.DISCONNECTED;
        if (!ServerPlayNetworking.canSend(player, ChatPayloads.Add.TYPE)
                || !ServerPlayNetworking.canSend(player, ChatPayloads.Replace.TYPE)
                || !ServerPlayNetworking.canSend(player, ChatPayloads.Remove.TYPE)) return Failure.UNSUPPORTED;
        UUID recipient = player.getUUID();
        var peer = peers.get(recipient);
        if (peer == null || peer.listener != player.connection) {
            if (peer != null) peer.close();
            peer = new Peer(player.connection);
            peers.put(recipient, peer);
        }
        if (++peer.sends > 64) return Failure.RATE_LIMITED;
        var encoded = prepare(owner, factory);
        if (encoded == null) return Failure.INVALID_CONTENT;
        var id = new ChatMessageId(peer.connectionId, ++peer.sequence);
        if (!peer.transmit(new ChatPayloads.Add(id, owner, encoded.bytes))) return Failure.DISCONNECTED;
        if (peer.messages.size() >= MAX_ACTIVE) {
            peer.retire(peer.messages.firstEntry().getValue(), ChatDeliveryStatus.EXPIRED, true);
        }
        var entry = new SentChatEntry(this, id, owner, recipient);
        entry.sent(encoded.content, ticks + ACK_TICKS);
        peer.messages.put(id, entry);
        return new ChatSendResult.Sent(entry);
    }

    private record Encoded(ChatCodecs.Content content, byte[] bytes) {}

    private @Nullable Encoded prepare(String owner, Supplier<ChatCodecs.Content> factory) {
        try {
            var content = factory.get();
            return new Encoded(content, ChatCodecs.encodeBody(registries(), content));
        } catch (RuntimeException failure) {
            LOG.warn("Rejected chat content from {} ({})", owner, failure.getClass().getName());
            return null;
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
        if (peer == null || ++peer.sends > 64) return false;
        long revision = entry.revision();
        var encoded = prepare(entry.moduleId(), factory);
        if (encoded == null || revision != entry.revision() || active(entry) != peer) return false;
        if (!peer.transmit(new ChatPayloads.Replace(entry.id(), revision + 1, encoded.bytes))) return false;
        entry.sent(encoded.content, ticks + ACK_TICKS);
        return true;
    }

    boolean remove(SentChatEntry entry) {
        var peer = active(entry);
        if (peer == null) return false;
        if (!peer.transmit(new ChatPayloads.Remove(entry.id(), entry.revision() + 1))) return false;
        peer.retire(entry, ChatDeliveryStatus.REMOVED, false);
        return true;
    }

    private @Nullable Peer sender(ServerPlayer player) {
        var peer = peers.get(player.getUUID());
        return peer != null && peer.listener == player.connection && current(player) ? peer : null;
    }

    private void status(ServerPlayer player, Status packet) {
        var peer = sender(player);
        if (peer == null || ++peer.reports > 256) return;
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

    private void action(ServerPlayer player, ChatPayloads.Action packet) {
        var peer = sender(player);
        if (peer == null || ++peer.actions > 16) return;
        var entry = peer.messages.get(packet.id());
        if (entry == null || entry.status != ChatDeliveryStatus.DISPLAYED || entry.card == null
                || entry.revision() != packet.revision() || entry.consumed) return;
        try {
            module(entry.moduleId()).invoke(player, entry, entry.card, packet.data());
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
            peer.sends = peer.actions = peer.reports = 0;
            var messages = peer.messages.values().iterator();
            while (messages.hasNext()) {
                var entry = messages.next();
                if (ticks < entry.deadline) continue;
                messages.remove();
                entry.finish(ChatDeliveryStatus.EXPIRED);
                peer.transmit(new ChatPayloads.Remove(entry.id(), entry.revision() + 1));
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
