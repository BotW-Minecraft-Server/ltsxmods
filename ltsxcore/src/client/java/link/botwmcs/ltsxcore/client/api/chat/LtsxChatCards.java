package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.client.chat.ChatCardRenderers;

/** 在 Fabric 的客户端初始化入口按共享定义登记一次，工厂在进程内有效，不捕获某一连接的对象。 */
public final class LtsxChatCards {
    private LtsxChatCards() {}

    public static <D> void register(ChatCardDefinition<D, ?> definition, ChatCardRenderer<D> renderer) {
        ChatCardRenderers.register(definition, renderer);
    }
}
