package link.botwmcs.ltsxcore.api.command;

import net.minecraft.core.GlobalPos;

import java.util.Optional;
import java.util.UUID;

/** 本次同步调用的原始发起者摘要。只用于当前处理器及其同步转调，不能作为授权结果。 */
public interface ActionContext {
    /** 手动 /function 沿用发起者。FUNCTION 表示原生服务器自动或定时执行。 */
    enum Source { PLAYER, LOCAL_CONSOLE, RCON, COMMAND_BLOCK, COMMAND_BLOCK_MINECART, FUNCTION }

    Source source();

    /** 命令或网络请求所属模块。 */
    String moduleId();

    /** 仅当发起者是玩家时提供。切换执行实体不会改变此值。 */
    Optional<UUID> playerId();

    /** 固定命令方块的原始维度与位置。矿车、玩家和控制台等来源为空。 */
    Optional<GlobalPos> blockPosition();
}
