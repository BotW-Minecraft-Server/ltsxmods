package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.server.MinecraftServer;

/** 整份存档的共享数据，有效期及返回语义见 {@link Storage}。 */
public interface GlobalStorage<T> extends Storage<MinecraftServer, T> {}
