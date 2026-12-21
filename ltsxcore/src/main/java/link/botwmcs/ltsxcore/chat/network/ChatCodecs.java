package link.botwmcs.ltsxcore.chat.network;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** 每次发送前完成有界编码，异步写包不再读取模块对象或可变组件。 */
public final class ChatCodecs {
    public static final int MAX_BODY = 65536;
    public static final int MAX_CARD = 32768;
    public static final int MAX_ACTION = 1024;
    private static final int MAX_SPANS = 256;

    private ChatCodecs() {}

    public sealed interface Content permits Text, Rich, Card {}
    public record Text(ChatType.@Nullable Bound type, Component text) implements Content {}
    public record Rich(ChatType.@Nullable Bound type, LtsxChatText text) implements Content {}
    public record Card(Identifier id, byte[] data) implements Content {}

    private static byte[] encode(RegistryAccess registries, int limit, Consumer<RegistryFriendlyByteBuf> writer) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(128, limit), registries);
        try {
            writer.accept(buffer);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return bytes;
        } finally {
            buffer.release();
        }
    }

    private static <T> T decode(RegistryAccess registries, byte[] bytes, Function<RegistryFriendlyByteBuf, T> reader) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes).asReadOnly(), registries);
        try {
            T value = Objects.requireNonNull(reader.apply(buffer));
            if (buffer.isReadable()) throw new IllegalArgumentException("Unexpected trailing chat data");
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

    public static byte[] encodeBody(RegistryAccess registries, Content content) {
        return encode(registries, MAX_BODY, buffer -> {
            switch (content) {
                case Text(var type, var text) -> {
                    buffer.writeByte(0);
                    writeType(buffer, type);
                    ComponentSerialization.STREAM_CODEC.encode(buffer, text);
                }
                case Rich(var type, var text) -> {
                    buffer.writeByte(1);
                    writeType(buffer, type);
                    if (text.spans().size() > MAX_SPANS) throw new IllegalArgumentException("Too many chat spans");
                    buffer.writeVarInt(text.spans().size());
                    for (var span : text.spans()) {
                        ComponentSerialization.STREAM_CODEC.encode(buffer, span.content());
                        buffer.writeBoolean(span.background() != null);
                        if (span.background() != null) buffer.writeMedium(span.background().getValue());
                    }
                }
                case Card(var id, var data) -> {
                    buffer.writeByte(2);
                    Identifier.STREAM_CODEC.encode(buffer, id);
                    buffer.writeByteArray(data);
                }
            }
        });
    }

    public static Content decodeBody(RegistryAccess registries, byte[] bytes) {
        return decode(registries, bytes, buffer -> switch (buffer.readUnsignedByte()) {
            case 0 -> new Text(readType(buffer), ComponentSerialization.STREAM_CODEC.decode(buffer));
            case 1 -> {
                var type = readType(buffer);
                int size = buffer.readVarInt();
                if (size < 0 || size > MAX_SPANS) throw new IllegalArgumentException("Invalid chat span count");
                var spans = new ArrayList<LtsxChatText.Span>(size);
                for (int i = 0; i < size; i++) {
                    var component = ComponentSerialization.STREAM_CODEC.decode(buffer);
                    var background = buffer.readBoolean() ? TextColor.fromRgb(buffer.readUnsignedMedium()) : null;
                    spans.add(new LtsxChatText.Span(component, background));
                }
                yield new Rich(type, new LtsxChatText(spans));
            }
            case 2 -> new Card(Identifier.STREAM_CODEC.decode(buffer), buffer.readByteArray(MAX_CARD));
            default -> throw new IllegalArgumentException("Unknown chat content");
        });
    }

    private static void writeType(RegistryFriendlyByteBuf buffer, ChatType.@Nullable Bound type) {
        buffer.writeBoolean(type != null);
        if (type != null) ChatType.Bound.STREAM_CODEC.encode(buffer, type);
    }

    private static ChatType.@Nullable Bound readType(RegistryFriendlyByteBuf buffer) {
        return buffer.readBoolean() ? ChatType.Bound.STREAM_CODEC.decode(buffer) : null;
    }
}
