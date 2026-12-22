package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.world.entity.Entity;

/** 已加载的非玩家实体数据，有效期及返回语义见 {@link Storage}。 */
public interface EntityStorage<T> extends Storage<Entity, T> {}
