package link.botwmcs.ltsxcore.api.chat;

/** 同步受理结果。Sent 仍需通过句柄查看客户端回执，不阻塞服务器线程。 */
public sealed interface ChatSendResult {
    record Sent(SentChatHandle handle) implements ChatSendResult {}

    enum Failure implements ChatSendResult {
        NOT_RUNNING, DISCONNECTED, UNSUPPORTED, RATE_LIMITED, INVALID_CONTENT
    }
}
