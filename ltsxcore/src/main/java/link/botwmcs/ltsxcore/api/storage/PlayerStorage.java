package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.server.level.ServerPlayer;

/** 当前在线玩家的数据，有效期及返回语义见 {@link Storage}。 */
public interface PlayerStorage<T> extends Storage<ServerPlayer, T> {}
