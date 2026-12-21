package link.botwmcs.ltsxcore.client.api.chat;

/** 仅在当前客户端聊天组件内唯一，清空后也不复用。不可用作网络标识。 */
public record ChatLineId(long value) {}
