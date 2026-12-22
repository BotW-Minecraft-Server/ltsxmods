package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;

/**
 * 客户端线程上的本地聊天历史。每次进入或退出 Play 时重新取得入口，旧入口抛出 IllegalStateException。
 * 新增消息只在本地展示，按客户端系统消息过滤。原版 ChatType.Bound 只负责装饰正文。
 */
public interface ClientChat {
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
