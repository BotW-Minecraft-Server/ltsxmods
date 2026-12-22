package link.botwmcs.ltsxcore.client.api.networking;

import java.util.function.BiConsumer;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.client.api.module.ClientRuntime;

/** 仅在客户端初始化时为本模块每个 S2C 声明登记一次。处理器在当前连接的客户端线程执行。 */
@FunctionalInterface
public interface ClientNetworkRegistration {
    <T> void receive(NetworkMessage<T> message, BiConsumer<ClientRuntime, T> handler);
}
