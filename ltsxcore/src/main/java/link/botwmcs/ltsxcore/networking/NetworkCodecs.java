package link.botwmcs.ltsxcore.networking;

import io.netty.buffer.Unpooled;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** 有界编码，发送前固定快照，解码必须消费完全部字节。 */
public final class NetworkCodecs {
    private NetworkCodecs() {}

    public static byte[] encode(RegistryAccess registries, int limit, Consumer<RegistryFriendlyByteBuf> writer) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(Math.min(128, limit), limit), registries);
        try {
            writer.accept(buffer);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return bytes;
        } finally {
            buffer.release();
        }
    }

    public static <T> T decode(RegistryAccess registries, byte[] bytes, Function<RegistryFriendlyByteBuf, T> reader) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes).asReadOnly(), registries);
        try {
            T value = Objects.requireNonNull(reader.apply(buffer));
            if (buffer.isReadable()) throw new IllegalArgumentException("Unexpected trailing network data");
            return value;
        } finally {
            buffer.release();
        }
    }

    public static <T> byte[] encode(RegistryAccess registries, int limit,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T value) {
        return encode(registries, limit, buffer -> codec.encode(buffer, Objects.requireNonNull(value)));
    }

    public static <T> T decode(RegistryAccess registries, byte[] bytes,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        return decode(registries, bytes, codec::decode);
    }
}
