package link.botwmcs.ltsxcore.api.networking;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;

/** 本次开服、本模块专属的 Play 通道。收发均在服务器线程，使用注册时的消息对象。 */
public interface ModuleNetworking {
    /** 仅在 onStart 绑定。每个 C2S 声明必须有且只有一个处理器。 */
    <T> void receive(NetworkMessage<T> message, BiConsumer<NetworkContext, T> handler);

    <T> NetworkSendResult send(ServerPlayer player, NetworkMessage<T> message, T value);

    default <T> Map<UUID, NetworkSendResult> send(NetworkTarget target, NetworkMessage<T> message, T value) {
        var results = new LinkedHashMap<UUID, NetworkSendResult>();
        for (var player : target.players()) results.put(player.getUUID(), send(player, message, value));
        return Map.copyOf(results);
    }
}
