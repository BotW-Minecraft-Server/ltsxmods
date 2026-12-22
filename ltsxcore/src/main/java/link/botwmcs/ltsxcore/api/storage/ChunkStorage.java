package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.world.level.chunk.LevelChunk;

/** 已加载的完整区块数据，有效期及返回语义见 {@link Storage}。 */
public interface ChunkStorage<T> extends Storage<LevelChunk, T> {}
