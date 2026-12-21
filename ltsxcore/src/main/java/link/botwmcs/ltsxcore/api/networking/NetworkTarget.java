package link.botwmcs.ltsxcore.api.networking;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** 在服务器线程选取当前收件人。只用于本次投递，不跨 tick 保留玩家。 */
public record NetworkTarget(List<ServerPlayer> players) {
    public NetworkTarget {
        players = List.copyOf(new LinkedHashSet<>(players));
    }

    public static NetworkTarget selected(Collection<ServerPlayer> players) {
        return new NetworkTarget(List.copyOf(players));
    }

    private static void check(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Select recipients on the server thread");
    }

    public static NetworkTarget all(MinecraftServer server) {
        check(server);
        return selected(PlayerLookup.all(server));
    }

    public static NetworkTarget level(ServerLevel level) {
        check(level.getServer());
        return selected(PlayerLookup.level(level));
    }

    public static NetworkTarget around(ServerLevel level, Vec3 center, double radius) {
        check(level.getServer());
        if (!Double.isFinite(radius) || radius < 0) throw new IllegalArgumentException("Invalid radius");
        return selected(PlayerLookup.around(level, center, radius));
    }

    public static NetworkTarget tracking(ServerLevel level, ChunkPos chunk) {
        check(level.getServer());
        return selected(PlayerLookup.tracking(level, chunk));
    }

    public static NetworkTarget tracking(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) throw new IllegalArgumentException("Not a server entity");
        check(level.getServer());
        return selected(PlayerLookup.tracking(entity));
    }
}
