package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.world.level.block.entity.BlockEntity;

/** 当前位置的方块实体数据，有效期及返回语义见 {@link Storage}。 */
public interface BlockEntityStorage<T> extends Storage<BlockEntity, T> {}
