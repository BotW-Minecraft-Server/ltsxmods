package link.botwmcs.ltsxcore.api.networking;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/** 双端共用一份声明。编码或语义不兼容时必须增加 version。codec 只在所属游戏线程执行。 */
public record NetworkMessage<T>(Identifier id, Direction direction, int version, NetworkLimits limits,
                                StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
    public enum Direction { C2S, S2C }

    public NetworkMessage {
        Objects.requireNonNull(id);
        Objects.requireNonNull(direction);
        Objects.requireNonNull(limits);
        Objects.requireNonNull(codec);
        if (version < 1 || id.getPath().isEmpty() || id.getPath().length() > 96
                || direction == Direction.C2S && limits.maxBytes() > 32767) {
            throw new IllegalArgumentException("Invalid network message " + id);
        }
    }
}
