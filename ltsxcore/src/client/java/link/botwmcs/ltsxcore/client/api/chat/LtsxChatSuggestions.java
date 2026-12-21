package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.ChatSuggestionProvider;
import link.botwmcs.ltsxcore.client.gui.ChatSuggestionProviders;
import org.jspecify.annotations.Nullable;

/**
 * 在 Fabric 客户端入口 onInitializeClient 中登记一次，提供者在客户端进程内有效。
 * 普通聊天输入和光标变化时同步查询。原版斜杠命令、选区和禁止发送的输入不参与。
 * 只采用离光标最近的有效起点，同范围按登记顺序合并，相同替换文本保留第一项。
 */
public final class LtsxChatSuggestions {
    private LtsxChatSuggestions() {}

    public static void register(ChatSuggestionProvider provider) {
        register(provider, null);
    }

    /** 可选图标在客户端绘制时按候选调用，不影响填入的文本。 */
    public static void register(ChatSuggestionProvider provider, @Nullable ChatSuggestionIcon icon) {
        ChatSuggestionProviders.register(provider, icon);
    }
}
