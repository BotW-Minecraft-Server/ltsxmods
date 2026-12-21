package link.botwmcs.ltsxcore.api.chat;

import java.util.List;

/**
 * 根据本次输入同步计算候选，未命中时返回空列表。调用方只读结果，按列表顺序处理。
 * 客户端登记后在客户端线程调用。只读本地数据，不等待网络，不捕获某次会话的玩家或世界。
 * 提供者只补全文本，命令的解释、授权与执行仍由业务模块负责。
 */
@FunctionalInterface
public interface ChatSuggestionProvider {
    List<ChatCandidate> suggest(ChatSuggestionContext input);
}
