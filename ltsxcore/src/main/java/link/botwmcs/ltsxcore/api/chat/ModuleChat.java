package link.botwmcs.ltsxcore.api.chat;

import link.botwmcs.ltsxcore.api.chat.ChatSendResult.Failure;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * 由 ModuleRuntime 按本服、本模块签发。仅在 onStart 登记卡片，运行期在所属服务器线程投递。
 * 内容在本次调用中编码。消息来源为服务器系统消息，原版 ChatType.Bound 只决定装饰。
 * 未登记或跨模块卡片、编码失败和超长内容返回 {@link Failure#INVALID_CONTENT}。
 */
public interface ModuleChat {
    <D> void registerCard(ChatCardDefinition<D, Void> definition);

    /** 同时登记交互卡片与处理器。使用双方共享的同一个声明，勿重复登记。 */
    <D, A> void onAction(ChatCardDefinition<D, A> definition, ChatCardAction<D, A> handler);

    default ChatSendResult sendMessage(ServerPlayer player, Component text) {
        return sendMessage(player, null, text);
    }

    default ChatSendResult sendMessage(ServerPlayer player, LtsxChatText text) {
        return sendMessage(player, null, text);
    }

    ChatSendResult sendMessage(ServerPlayer player, ChatType.@Nullable Bound type, Component text);

    ChatSendResult sendMessage(ServerPlayer player, ChatType.@Nullable Bound type, LtsxChatText text);

    <D> ChatSendResult sendCard(ServerPlayer player, ChatCardDefinition<D, ?> definition, D data);
}
