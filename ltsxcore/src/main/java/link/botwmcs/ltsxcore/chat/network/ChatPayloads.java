package link.botwmcs.ltsxcore.chat.network;

import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** 外层只读取定长字段和有界字节串。卡片编解码器在所属游戏线程执行。 */
public final class ChatPayloads {
    private ChatPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("ltsxcore", "chat/" + name));
    }

    public record Add(ChatMessageId id, String moduleId, byte[] body) implements CustomPacketPayload {
        public static final Type<Add> TYPE = ChatPayloads.type("add");
        @Override public Type<Add> type() { return TYPE; }
    }

    public record Replace(ChatMessageId id, long revision, byte[] body) implements CustomPacketPayload {
        public static final Type<Replace> TYPE = ChatPayloads.type("replace");
        @Override public Type<Replace> type() { return TYPE; }
    }

    public record Remove(ChatMessageId id, long revision) implements CustomPacketPayload {
        public static final Type<Remove> TYPE = ChatPayloads.type("remove");
        @Override public Type<Remove> type() { return TYPE; }
    }

    public record Status(ChatMessageId id, long revision, byte result) implements CustomPacketPayload {
        public static final Type<Status> TYPE = ChatPayloads.type("status");
        public static final byte DISPLAYED = 1, REJECTED = 2, EXPIRED = 3;
        @Override public Type<Status> type() { return TYPE; }
    }

    public record Action(ChatMessageId id, long revision, byte[] data) implements CustomPacketPayload {
        public static final Type<Action> TYPE = ChatPayloads.type("action");
        @Override public Type<Action> type() { return TYPE; }
    }

    public static void register() {
        StreamCodec<RegistryFriendlyByteBuf, ChatMessageId> id = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, ChatMessageId::connectionId,
                ByteBufCodecs.VAR_LONG, ChatMessageId::sequence, ChatMessageId::new);
        var revision = ByteBufCodecs.VAR_LONG;
        var body = ByteBufCodecs.byteArray(ChatCodecs.MAX_BODY);
        var down = PayloadTypeRegistry.clientboundPlay();
        down.register(Add.TYPE, StreamCodec.composite(id, Add::id, ByteBufCodecs.stringUtf8(64), Add::moduleId,
                body, Add::body, Add::new));
        down.register(Replace.TYPE, StreamCodec.composite(id, Replace::id, revision, Replace::revision,
                body, Replace::body, Replace::new));
        down.register(Remove.TYPE, StreamCodec.composite(id, Remove::id, revision, Remove::revision, Remove::new));
        var up = PayloadTypeRegistry.serverboundPlay();
        up.register(Status.TYPE, StreamCodec.composite(id, Status::id, revision, Status::revision,
                ByteBufCodecs.BYTE, Status::result, Status::new));
        up.register(Action.TYPE, StreamCodec.composite(id, Action::id, revision, Action::revision,
                ByteBufCodecs.byteArray(ChatCodecs.MAX_ACTION), Action::data, Action::new));
    }
}
