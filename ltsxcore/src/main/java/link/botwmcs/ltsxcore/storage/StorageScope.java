package link.botwmcs.ltsxcore.storage;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Locale;

enum StorageScope {
    GLOBAL, DIMENSION, PLAYER, CHUNK, ENTITY, BLOCK_ENTITY;

    final String key = name().toLowerCase(Locale.ROOT);

    /** getChunkNow 和已加载的对象表都不会为验证引用而创建区块或机器。 */
    boolean current(MinecraftServer server, Object target) {
        return switch (this) {
            case GLOBAL -> target == server;
            case DIMENSION -> target instanceof ServerLevel level && currentLevel(server, level);
            case PLAYER -> target instanceof ServerPlayer player && currentEntity(server, player)
                    && server.getPlayerList().getPlayer(player.getUUID()) == player;
            case ENTITY -> target instanceof Entity entity && !(entity instanceof ServerPlayer)
                    && currentEntity(server, entity);
            case CHUNK -> target instanceof LevelChunk chunk && chunk.getLevel() instanceof ServerLevel level
                    && currentLevel(server, level)
                    && level.getChunkSource().getChunkNow(chunk.getPos().x(), chunk.getPos().z()) == chunk;
            case BLOCK_ENTITY -> {
                if (!(target instanceof BlockEntity block) || block.isRemoved()
                        || !(block.getLevel() instanceof ServerLevel level) || !currentLevel(server, level)) yield false;
                var pos = block.getBlockPos();
                var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                yield chunk != null && chunk.getBlockEntities().get(pos) == block;
            }
        };
    }

    private static boolean currentEntity(MinecraftServer server, Entity entity) {
        return !entity.isRemoved() && entity.level() instanceof ServerLevel level && currentLevel(server, level)
                && level.getEntity(entity.getId()) == entity;
    }

    private static boolean currentLevel(MinecraftServer server, ServerLevel level) {
        return server.getLevel(level.dimension()) == level;
    }
}
