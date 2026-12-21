package link.botwmcs.ltsxcore.networking;

import java.util.List;
import java.util.function.Consumer;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake.Protocol;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake.Reply;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake.Request;
import link.botwmcs.ltsxcore.module.ModuleManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/** Configuration 由核心独占。接收器只保留当前任务的状态，不在网络线程解析模块实例。 */
public final class ConfigurationNetwork {
    private static final PacketContext.Key<NetworkMetrics> METRICS = PacketContext.key(
            Identifier.fromNamespaceAndPath("ltsxcore", "network_metrics"));
    static final List<String> CHANNELS = List.of("configuration.s2c." + Request.TYPE.id(),
            "configuration.c2s." + Reply.TYPE.id(), "configuration.c2s." + Protocol.TYPE.id());

    private ConfigurationNetwork() {}

    public static void install(ModuleManager modules, String releaseId) {
        if (releaseId.isBlank() || releaseId.length() > 128) throw new IllegalArgumentException("Invalid release id");
        PayloadTypeRegistry.clientboundConfiguration().register(Request.TYPE, measured(CHANNELS.get(0),
                UUIDUtil.STREAM_CODEC.map(Request::new, Request::requestId)));
        PayloadTypeRegistry.serverboundConfiguration().register(Reply.TYPE, measured(CHANNELS.get(1),
                StreamCodec.composite(UUIDUtil.STREAM_CODEC, Reply::requestId,
                        ByteBufCodecs.stringUtf8(128), Reply::releaseId, Reply::new)));
        PayloadTypeRegistry.serverboundConfiguration().register(Protocol.TYPE, measured(CHANNELS.get(2),
                StreamCodec.composite(UUIDUtil.STREAM_CODEC, Protocol::requestId,
                        ByteBufCodecs.stringUtf8(64), Protocol::digest, Protocol::new)));

        ServerConfigurationConnectionEvents.CONFIGURE.register((listener, server) -> {
            var metrics = modules.networkMetrics(server);
            if (metrics == null || !ServerConfigurationNetworking.canSend(listener, Request.TYPE)) {
                ReleaseHandshake.reject(listener, "请使用配套的 LTSX NEXT 客户端");
                return;
            }
            var context = listener.getPacketContext();
            context.set(METRICS, metrics);
            context.set(WirePayload.INBOX, new WirePayload.Inbox(metrics));
            listener.addTask(new ReleaseHandshake(listener, releaseId, modules.registry().digest()));
        });
    }

    public static void prepareClient(PacketContext context) {
        context.set(WirePayload.INBOX, new WirePayload.Inbox(null));
    }

    public static boolean start(ServerConfigurationPacketListenerImpl listener, Consumer<Packet<?>> sender,
            Request request, Consumer<Reply> reply, Consumer<Protocol> proof) {
        if (!ServerConfigurationNetworking.registerReceiver(listener, Reply.TYPE, (p, ctx) -> reply.accept(p))) {
            return false;
        }
        if (!ServerConfigurationNetworking.registerReceiver(listener, Protocol.TYPE, (p, ctx) -> proof.accept(p))) {
            ServerConfigurationNetworking.unregisterReceiver(listener, Reply.TYPE.id());
            return false;
        }
        sender.accept(ServerConfigurationNetworking.createClientboundPacket(request));
        return true;
    }

    public static void finish(ServerConfigurationPacketListenerImpl listener, boolean accepted) {
        ServerConfigurationNetworking.unregisterReceiver(listener, Reply.TYPE.id());
        ServerConfigurationNetworking.unregisterReceiver(listener, Protocol.TYPE.id());
        if (!accepted) listener.getPacketContext().orElseThrow(METRICS).configuration(CHANNELS.getFirst()).reject();
    }

    private static <T extends CustomPacketPayload> StreamCodec<FriendlyByteBuf, T> measured(
            String name, StreamCodec<? super FriendlyByteBuf, T> codec) {
        return new StreamCodec<>() {
            @Override public T decode(FriendlyByteBuf buffer) {
                var metrics = PacketContext.orElseThrow().get(METRICS);
                int size = buffer.readableBytes();
                try {
                    T packet = codec.decode(buffer);
                    if (buffer.isReadable()) throw new IllegalArgumentException("Trailing configuration data");
                    if (metrics != null) metrics.configuration(name).accept(size);
                    return packet;
                } catch (RuntimeException failure) {
                    if (metrics != null) metrics.configuration(name).malformed();
                    throw failure;
                }
            }

            @Override public void encode(FriendlyByteBuf buffer, T packet) {
                var metrics = PacketContext.orElseThrow().get(METRICS);
                int start = buffer.writerIndex();
                codec.encode(buffer, packet);
                if (metrics != null) metrics.configuration(name).accept(buffer.writerIndex() - start);
            }
        };
    }
}
