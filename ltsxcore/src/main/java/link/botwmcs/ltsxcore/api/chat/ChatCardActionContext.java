package link.botwmcs.ltsxcore.api.chat;

import net.minecraft.server.level.ServerPlayer;

/**
 * 仅在本次服务器线程回调中有效。player 来自实际连接，data 是服务端发送的当前版本快照。
 * action 来自客户端，只表示请求。可保留 handle 供稍后重写，不保留玩家对象。
 */
public record ChatCardActionContext<D>(ServerPlayer player, SentChatHandle handle, D data) {}
