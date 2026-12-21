package link.botwmcs.ltsxcore.client.api.networking;

import java.util.Optional;
import java.util.function.BiConsumer;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.client.networking.ClientNetworkSession;

public final class LtsxClientNetworking {
    private LtsxClientNetworking() {}

    /** 在客户端初始化时对每个 S2C 声明绑定一次。处理器在客户端线程执行。 */
    public static <T> void receive(NetworkMessage<T> message, BiConsumer<ClientNetworking, T> handler) {
        ClientNetworkSession.receive(message, handler);
    }

    public static Optional<ClientNetworking> current() {
        return ClientNetworkSession.current();
    }
}
