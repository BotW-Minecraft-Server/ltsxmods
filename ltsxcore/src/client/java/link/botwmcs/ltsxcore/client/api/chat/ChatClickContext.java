package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.client.chat.ClientChatSession;
import net.minecraft.client.input.MouseButtonEvent;

/** 仅在本次点击中读取。x、y 从消息左上角计量，event 保留屏幕坐标和修饰键。 */
public record ChatClickContext(ChatLineHandle handle, ChatLineLayout layout, int width,
                               double x, double y, MouseButtonEvent event, boolean doubleClick, long revision) {
    public ChatClickContext(ChatLineHandle handle, ChatLineLayout layout, int width,
                            double x, double y, MouseButtonEvent event, boolean doubleClick) {
        this(handle, layout, width, x, y, event, doubleClick, handle.revision());
    }

    /** 在本次点击提交操作意图。返回 true 仅表示请求已发出，结果以服务端后续版本为准。 */
    public <A> boolean sendAction(ChatCardDefinition<?, A> definition, A action) {
        return ClientChatSession.sendAction(handle, revision, definition, action);
    }
}
