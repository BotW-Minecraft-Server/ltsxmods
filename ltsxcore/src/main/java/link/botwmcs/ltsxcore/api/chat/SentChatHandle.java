package link.botwmcs.ltsxcore.api.chat;

import java.util.UUID;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * 本次连接中单个收件人的可写消息引用。只在所属服务器线程使用，勿交给无关模块。
 * 更新保留 ID、归属和收件人。失效、限流或内容错误返回 false。成功入队不等于玩家已读。
 */
public interface SentChatHandle {
    ChatMessageId id();
    String moduleId();
    UUID recipient();
    long revision();
    ChatDeliveryStatus status();

    default boolean replace(Component text) {
        return replace(null, text);
    }

    default boolean replace(LtsxChatText text) {
        return replace(null, text);
    }

    boolean replace(ChatType.@Nullable Bound type, Component text);
    boolean replace(ChatType.@Nullable Bound type, LtsxChatText text);
    <D> boolean replaceCard(ChatCardDefinition<D, ?> definition, D data);
    boolean remove();
}
