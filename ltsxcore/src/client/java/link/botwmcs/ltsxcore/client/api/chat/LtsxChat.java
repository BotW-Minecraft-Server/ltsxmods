package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

/**
 * 当前客户端的聊天历史。进入游戏后在客户端线程获取和使用，不跨连接保存。
 * 新增消息只在本地展示，按客户端系统消息过滤。原版 ChatType.Bound 只负责装饰正文。
 */
public interface LtsxChat {
    /** 在 Fabric 客户端初始化时订阅一次。本地新增、重写和历史恢复均不触发。 */
    Event<ChatMessageReceived> RECEIVED = EventFactory.createArrayBacked(ChatMessageReceived.class,
            listeners -> (message, handle) -> {
                for (var listener : listeners) {
                    try {
                        listener.onReceived(message, handle);
                    } catch (RuntimeException failure) {
                        LoggerFactory.getLogger("ltsxcore/chat").warn("Chat listener {} failed with {}",
                                listener.getClass().getName(), failure.getClass().getName());
                    }
                }
            });

    static LtsxChat get() {
        var client = Minecraft.getInstance();
        if (!client.isSameThread()) throw new IllegalStateException("Chat requires the client thread");
        if (client.gui == null || !(client.gui.getChat() instanceof LtsxChat chat)) {
            throw new IllegalStateException("LTSX chat is not available");
        }
        return chat;
    }

    /** 添加文字、卡片或自定义消息行。被过滤时返回已失效的句柄。 */
    ChatLineHandle addLine(ChatLine line);

    /** 为纯本地消息标注展示归属，不授予任何服务端操作权限。 */
    ChatLineHandle addLine(String moduleId, ChatLine line);

    default ChatLineHandle addMessage(Component content) {
        return addLine(ComponentChatLine.of(content));
    }

    default ChatLineHandle addMessage(LtsxChatText content) {
        return addLine(ComponentChatLine.of(content));
    }

    default ChatLineHandle addMessage(ChatType.Bound type, Component body) {
        return addLine(ComponentChatLine.of(type, body));
    }

    default ChatLineHandle addMessage(ChatType.Bound type, LtsxChatText body) {
        return addLine(ComponentChatLine.of(type, body));
    }

    /** 消息存在且未被当前过滤器隐藏时滚动到该条消息。 */
    boolean scrollTo(ChatLineId id);

    void scrollToBottom();
}
