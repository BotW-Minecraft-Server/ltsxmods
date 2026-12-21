package link.botwmcs.ltsxcore.client.api.chat;

import net.minecraft.client.multiplayer.chat.GuiMessage;

/**
 * 在客户端线程同步通知已通过过滤并进入历史的原版消息。original 是只读的原始显示内容。
 * 可以保留本次会话的句柄来更新显示，使用前检查是否仍有效。不要重新投递原消息。
 */
@FunctionalInterface
public interface ChatMessageReceived {
    void onReceived(GuiMessage original, ChatLineHandle handle);
}
