package link.botwmcs.ltsxcore.api.permission;

import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.command.CommandPolicy;
import net.minecraft.server.level.ServerPlayer;

/** 声明入口仅可登记，本服运行入口仅可查询。业务模块无需直接依赖 LuckPerms。 */
public interface LtsxPerm {
    /** 在 register 回调中声明本模块拥有的节点及说明，不修改玩家或组。 */
    void register(String node, String description);

    /** 在本服线程查询当前在线玩家。传入目标玩家不能证明操作由他发起。 */
    PermissionResult check(ServerPlayer player, String node);

    /** 在业务执行点复核原始玩家的 LP 节点。非玩家返回 INVALID_ACTOR。 */
    PermissionResult check(ActionContext action, String node);

    /** 用业务自己声明的策略复核原始操作。只在签发它的同步命令或网络处理器内有效。 */
    PermissionResult checkPolicy(ActionContext action, CommandPolicy policy);
}
