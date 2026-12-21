package link.botwmcs.ltsxcore.chat.network;

import java.util.List;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.api.networking.NetworkLimits;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import static link.botwmcs.ltsxcore.api.networking.NetworkMessage.Direction.*;

/** 保留 4.3 的标识和字段顺序，大小上限包含消息 ID、版本和长度前缀。 */
public final class ChatPayloads {
    private ChatPayloads() {}

    public record Add(ChatMessageId id, String moduleId, byte[] body) {}
    public record Replace(ChatMessageId id, long revision, byte[] body) {}
    public record Remove(ChatMessageId id, long revision) {}
    public record Status(ChatMessageId id, long revision, byte result) {
        public static final byte DISPLAYED = 1, REJECTED = 2, EXPIRED = 3;
    }
    public record Action(ChatMessageId id, long revision, byte[] data) {}

    private static <T> NetworkMessage<T> message(String name, NetworkMessage.Direction direction, int size,
            int count, StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        return new NetworkMessage<>(Identifier.fromNamespaceAndPath("ltsxcore", "chat/" + name),
                direction, 1, new NetworkLimits(size, count), codec);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, ChatMessageId> ID = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ChatMessageId::connectionId,
            ByteBufCodecs.VAR_LONG, ChatMessageId::sequence, ChatMessageId::new);
    public static final NetworkMessage<Add> ADD = message("add", S2C, ChatCodecs.MAX_BODY + 256, 64,
            StreamCodec.composite(ID, Add::id, ByteBufCodecs.stringUtf8(64), Add::moduleId,
                    ByteBufCodecs.byteArray(ChatCodecs.MAX_BODY), Add::body, Add::new));
    public static final NetworkMessage<Replace> REPLACE = message("replace", S2C, ChatCodecs.MAX_BODY + 48, 64,
            StreamCodec.composite(ID, Replace::id, ByteBufCodecs.VAR_LONG, Replace::revision,
                    ByteBufCodecs.byteArray(ChatCodecs.MAX_BODY), Replace::body, Replace::new));
    public static final NetworkMessage<Remove> REMOVE = message("remove", S2C, 36, 256,
            StreamCodec.composite(ID, Remove::id, ByteBufCodecs.VAR_LONG, Remove::revision, Remove::new));
    public static final NetworkMessage<Status> STATUS = message("status", C2S, 37, 256,
            StreamCodec.composite(ID, Status::id, ByteBufCodecs.VAR_LONG, Status::revision,
                    ByteBufCodecs.BYTE, Status::result, Status::new));
    public static final NetworkMessage<Action> ACTION = message("action", C2S, ChatCodecs.MAX_ACTION + 48, 16,
            StreamCodec.composite(ID, Action::id, ByteBufCodecs.VAR_LONG, Action::revision,
                    ByteBufCodecs.byteArray(ChatCodecs.MAX_ACTION), Action::data, Action::new));
    public static final List<NetworkMessage<?>> ALL = List.of(ADD, REPLACE, REMOVE, STATUS, ACTION);
}
