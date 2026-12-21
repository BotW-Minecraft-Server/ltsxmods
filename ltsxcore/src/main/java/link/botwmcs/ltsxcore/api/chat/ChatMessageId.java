package link.botwmcs.ltsxcore.api.chat;

import java.util.UUID;

/** 由服务端按连接生成，序号从 1 开始。仅用于当前连接，不能视为授权凭据。 */
public record ChatMessageId(UUID connectionId, long sequence) {}
