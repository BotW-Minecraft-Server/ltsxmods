package link.botwmcs.ltsxcore.networking;

import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Fabric 的外层沿用原通道标识和原始字节。Netty 不执行模块 codec，也不读玩家或世界。 */
public record WirePayload(Type<WirePayload> type, byte[] bytes, Inbox inbox) implements CustomPacketPayload {
    static final PacketContext.Key<Inbox> INBOX = PacketContext.key(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("ltsxcore", "inbox"));

    /** 按连接限制已解码、尚未交付游戏线程的帧。超预算时在分配数组前终止连接。 */
    static final class Inbox {
        private final NetworkMetrics metrics;
        private int pending, bytes;

        Inbox(NetworkMetrics metrics) { this.metrics = metrics; }

        synchronized void reserve(NetworkMessage<?> message, int size) {
            if (size > message.limits().maxBytes() || pending >= 1024 || size > 8 * 1024 * 1024 - bytes) {
                if (metrics != null) {
                    var count = metrics.traffic(message.id().getNamespace(), message);
                    if (size > message.limits().maxBytes()) count.malformed();
                    else count.limit();
                }
                throw new IllegalArgumentException("Network payload budget exceeded: " + message.id());
            }
            pending++;
            bytes += size;
        }

        synchronized void release(int size) {
            pending--;
            bytes -= size;
        }
    }

    public static <T> WirePayload encode(NetworkMessage<T> message, RegistryAccess registry, T value) {
        return new WirePayload(new Type<>(message.id()),
                NetworkCodecs.encode(registry, message.limits().maxBytes(), message.codec(), value), null);
    }

    public <T> T decode(NetworkMessage<T> message, RegistryAccess registry) {
        return NetworkCodecs.decode(registry, bytes, message.codec());
    }

    public void received() {
        if (inbox != null) inbox.release(bytes.length);
    }

    static StreamCodec<RegistryFriendlyByteBuf, WirePayload> codec(NetworkMessage<?> message) {
        var type = new Type<WirePayload>(message.id());
        return new StreamCodec<>() {
            @Override public WirePayload decode(RegistryFriendlyByteBuf buffer) {
                int size = buffer.readableBytes();
                var inbox = PacketContext.orElseThrow().orElseThrow(INBOX);
                inbox.reserve(message, size);
                var data = new byte[size];
                buffer.readBytes(data);
                return new WirePayload(type, data, inbox);
            }

            @Override public void encode(RegistryFriendlyByteBuf buffer, WirePayload payload) {
                if (payload.bytes.length > message.limits().maxBytes()) throw new IllegalArgumentException("Oversize");
                buffer.writeBytes(payload.bytes);
            }
        };
    }
}
