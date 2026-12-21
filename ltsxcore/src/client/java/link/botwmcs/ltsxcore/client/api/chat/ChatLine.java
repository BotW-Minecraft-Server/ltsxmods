package link.botwmcs.ltsxcore.client.api.chat;

import net.minecraft.network.chat.Component;

/** 一条逻辑消息。所有回调在客户端线程执行，消息移出历史后停止调用。 */
public interface ChatLine {
    /** 首次加入时供原版可见性过滤器读取。卡片可返回有意义的文字摘要。 */
    default Component content() {
        return Component.empty();
    }

    /** 返回可缓存的布局。只测量内容，不能在排版中增删消息。 */
    ChatLineLayout layout(ChatLayoutContext context);

    /** 仅聊天界面打开且原版未处理时调用。消费点击后返回 true。 */
    default boolean mouseClicked(ChatClickContext context) {
        return false;
    }

    /** 每个客户端 tick 调用，允许通过句柄替换、重排或移除本条消息。 */
    default void tick(ChatLineHandle handle) {}
}
