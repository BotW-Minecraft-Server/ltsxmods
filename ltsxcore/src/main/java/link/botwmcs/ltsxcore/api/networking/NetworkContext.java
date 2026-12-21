package link.botwmcs.ltsxcore.api.networking;

import java.util.UUID;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import net.minecraft.server.level.ServerPlayer;

/** 真实发起者。只在当前同步接收回调中使用，转调时原样传递 action。 */
public record NetworkContext(ServerPlayer player, UUID serverId, UUID connectionId, ActionContext action) {}
