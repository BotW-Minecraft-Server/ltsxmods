package link.botwmcs.ltsxcore.api.chat;

import link.botwmcs.ltsxcore.api.command.ActionContext;
import net.minecraft.server.level.ServerPlayer;

/**
 * 仅在本次服务器线程回调中有效。player 来自实际连接，data 是服务端发送的当前版本快照。
 * action 是核心签发的原始操作身份，同步转调时原样传递。回调第二个参数才是客户端载荷。
 * 可保留 handle 供稍后重写，不保留玩家对象或操作身份。
 */
public record ChatCardActionContext<D>(ServerPlayer player, SentChatHandle handle, D data, ActionContext action) {}
