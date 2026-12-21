package link.botwmcs.ltsxcore.client.api.chat;

import java.util.Optional;
import java.util.function.UnaryOperator;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import net.minecraft.network.chat.Component;

/**
 * 限客户端线程使用。替换后仍指向同一条消息，保留位置和原始时间，不再次触发接收事件。
 * 消息被过滤拒绝、删除、淘汰、清空或断线后失效，失效句柄不能重建消息。
 */
public interface ChatLineHandle {
    ChatLineId id();

    /** 逻辑消息的初始归属。原版消息为 ltsxcore，替换展示内容不会转移归属。 */
    String moduleId();

    /** 仅服务端模块投递有跨端 ID。 */
    Optional<ChatMessageId> messageId();

    /** 最近应用的服务端版本。原版和本地消息为 0。 */
    long revision();

    Optional<ChatLine> current();

    default boolean isPresent() {
        return current().isPresent();
    }

    boolean replace(ChatLine line);

    default boolean replace(Component content) {
        return replace(ComponentChatLine.of(content));
    }

    default boolean replace(LtsxChatText content) {
        return replace(ComponentChatLine.of(content));
    }

    default boolean update(UnaryOperator<ChatLine> edit) {
        var line = current();
        return line.isPresent() && replace(edit.apply(line.get()));
    }

    boolean remove();

    /** 卡片本身的高度或布局发生变化时请求重新测量。replace 已自动重排。 */
    void invalidateLayout();
}
