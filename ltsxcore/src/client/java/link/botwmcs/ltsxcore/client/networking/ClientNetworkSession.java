package link.botwmcs.ltsxcore.client.networking;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.api.networking.NetworkSendResult;
import link.botwmcs.ltsxcore.client.api.chat.ClientChat;
import link.botwmcs.ltsxcore.client.accessory.ClientAccessoryView;
import link.botwmcs.ltsxcore.client.api.accessory.ClientAccessories;
import link.botwmcs.ltsxcore.client.api.module.ClientRuntime;
import link.botwmcs.ltsxcore.client.api.networking.ClientNetworking;
import link.botwmcs.ltsxcore.client.gui.components.LtsxChatComponent;
import link.botwmcs.ltsxcore.client.module.ClientRegistrations;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake;
import link.botwmcs.ltsxcore.networking.ConfigurationNetwork;
import link.botwmcs.ltsxcore.networking.WirePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.slf4j.LoggerFactory;

import static link.botwmcs.ltsxcore.api.networking.NetworkMessage.Direction.*;
import static link.botwmcs.ltsxcore.api.networking.NetworkSendResult.*;

public final class ClientNetworkSession implements ClientNetworking, ClientRuntime {
    private final ClientAccessories accessories = new ClientAccessoryView(this);

    @Override public ClientAccessories accessories() { return accessories; }

    private static final Map<NetworkMessage<?>, BiConsumer<ClientRuntime, ?>> HANDLERS = new IdentityHashMap<>();
    private static volatile boolean ready;
    private static ClientNetworkSession active;
    private ClientPacketListener listener;
    private PacketSender sender;

    private ClientNetworkSession(ClientPacketListener listener, PacketSender sender) {
        this.listener = listener;
        this.sender = sender;
    }

    public static void install(BiConsumer<ClientPacketListener, ClientNetworking> join, Runnable disconnect) {
        var registry = LtsxCore.networkRegistry();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            ClientRegistrations.freeze();
            for (var message : registry.messages()) {
                if (message.direction() == S2C && !HANDLERS.containsKey(message)) {
                    throw new IllegalStateException("Missing client receiver " + message.id());
                }
            }
            ready = true;
        });
        if (!ClientConfigurationNetworking.registerGlobalReceiver(ReleaseHandshake.Request.TYPE, (request, ctx) -> {
            ConfigurationNetwork.prepareClient(ctx.packetContext());
            ctx.responseSender().sendPacket(new ReleaseHandshake.Reply(request.requestId(), LtsxCore.releaseId()));
            ctx.responseSender().sendPacket(new ReleaseHandshake.Protocol(request.requestId(),
                    ready ? registry.digest() : ""));
        })) throw new IllegalStateException("Duplicate release receiver");

        ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
            if (active != null) active.close(disconnect);
            active = new ClientNetworkSession(listener, sender);
            join.accept(listener, active);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(() -> {
            if (active != null && active.listener == listener) active.close(disconnect);
        }));
    }

    public static <T> void receive(NetworkMessage<T> message, BiConsumer<ClientRuntime, T> handler) {
        if (ready) throw new IllegalStateException("Register during client initialization");
        LtsxCore.networkRegistry().require(message, S2C);
        if (HANDLERS.putIfAbsent(message, Objects.requireNonNull(handler)) != null) {
            throw new IllegalArgumentException("Duplicate client receiver " + message.id());
        }
        var type = new CustomPacketPayload.Type<WirePayload>(message.id());
        if (!ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) -> {
            try {
                var session = active;
                if (session == null || session.sender != context.responseSender() || !session.isCurrent()) return;
                var value = payload.decode(message, session.listener.registryAccess());
                if (session.isCurrent()) handler.accept(session, value);
            } catch (RuntimeException error) {
                LoggerFactory.getLogger("ltsxcore/network").warn("Client receiver {} failed with {}", message.id(),
                        error.getClass().getName());
            } finally {
                payload.received();
            }
        })) {
            HANDLERS.remove(message);
            throw new IllegalStateException("Duplicate Fabric receiver " + message.id());
        }
    }

    public static Optional<ClientRuntime> current() {
        RenderSystem.assertOnRenderThread();
        return active != null && active.isCurrent() ? Optional.of(active) : Optional.empty();
    }

    @Override public ClientChat chat() {
        if (!isCurrent()) throw new IllegalStateException("Inactive Play session");
        return LtsxChatComponent.get().view();
    }

    @Override public ClientNetworking networking() {
        return this;
    }

    @Override public boolean isCurrent() {
        var client = Minecraft.getInstance();
        return client.isSameThread() && this == active && listener == client.getConnection()
                && listener.isAcceptingMessages();
    }

    @Override public <T> NetworkSendResult send(NetworkMessage<T> message, T value) {
        RenderSystem.assertOnRenderThread();
        if (!isCurrent()) return DISCONNECTED;
        LtsxCore.networkRegistry().require(message, C2S);
        if (!ClientPlayNetworking.canSend(message.id())) return UNSUPPORTED;
        WirePayload payload;
        try {
            payload = WirePayload.encode(message, listener.registryAccess(), value);
        } catch (RuntimeException error) {
            return INVALID_CONTENT;
        }
        if (!isCurrent()) return DISCONNECTED;
        try {
            sender.sendPacket(payload);
            return SENT;
        } catch (RuntimeException error) {
            return DISCONNECTED;
        }
    }

    private void close(Runnable disconnect) {
        active = null;
        sender = null;
        listener = null;
        disconnect.run();
    }
}
