package link.botwmcs.ltsxcore.api.chat;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * 模块两端共享的卡片声明。id 的命名空间必须为模块 ID。编解码器须限制集合和字符串长度，
 * 不捕获某次开服的对象，也不保留缓冲区。仅展示的卡片使用 Void 操作类型。
 */
public record ChatCardDefinition<D, A>(Identifier id, StreamCodec<? super RegistryFriendlyByteBuf, D> dataCodec,
                                       @Nullable StreamCodec<? super RegistryFriendlyByteBuf, A> actionCodec) {
    public ChatCardDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(dataCodec);
    }

    public static <D> ChatCardDefinition<D, Void> create(Identifier id,
            StreamCodec<? super RegistryFriendlyByteBuf, D> data) {
        return new ChatCardDefinition<>(id, data, null);
    }

    public static <D, A> ChatCardDefinition<D, A> create(Identifier id,
            StreamCodec<? super RegistryFriendlyByteBuf, D> data, StreamCodec<? super RegistryFriendlyByteBuf, A> action) {
        return new ChatCardDefinition<>(id, data, Objects.requireNonNull(action));
    }
}
