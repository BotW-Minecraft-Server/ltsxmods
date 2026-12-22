package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.nbt.CompoundTag;

/**
 * 将旧记录的业务 NBT 副本转换到目标版本，允许原地修改副本。
 * 模块负责全部受支持的路径，无法转换时抛出异常。不得修改游戏状态或发放奖励。
 */
@FunctionalInterface
public interface StorageMigration {
    /**
     * 只有已知旧存档在引入版本封装前就存在时才覆盖此方法。
     * 仅检查没有 version 字段的原始 compound 副本。明确识别后以来源版本 0 迁移。
     */
    default boolean recognizesUnversioned(CompoundTag data) { return false; }

    CompoundTag migrate(int fromVersion, int toVersion, CompoundTag data);
}
