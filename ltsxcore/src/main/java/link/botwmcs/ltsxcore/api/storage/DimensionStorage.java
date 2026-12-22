package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.server.level.ServerLevel;

/** 当前维度的独立数据，有效期及返回语义见 {@link Storage}。 */
public interface DimensionStorage<T> extends Storage<ServerLevel, T> {}
