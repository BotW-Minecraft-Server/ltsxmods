package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionProvider;
import org.jspecify.annotations.Nullable;

/** 仅在客户端声明回调中使用。工厂、提供者和监听器不应持有单次连接的对象。 */
public interface ClientChatRegistration {
    /** 卡片标识属于当前模组且只登记一次。每次收到完整状态时创建新的显示内容。 */
    <D> void registerCard(ChatCardDefinition<D, ?> definition, ChatCardRenderer<D> renderer);

    default void registerSuggestion(ChatSuggestionProvider provider) {
        registerSuggestion(provider, null);
    }

    /** 同一提供者对象只登记一次。同范围候选按登记顺序合并，图标不改变填入的文本。 */
    void registerSuggestion(ChatSuggestionProvider provider, @Nullable ChatSuggestionIcon icon);

    /** 在客户端线程观察通过过滤的原版消息。本地新增、重写和历史恢复不触发。 */
    void onReceived(ChatMessageReceived listener);
}
