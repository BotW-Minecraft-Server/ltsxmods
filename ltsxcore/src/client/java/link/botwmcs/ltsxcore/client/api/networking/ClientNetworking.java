package link.botwmcs.ltsxcore.client.api.networking;

import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.api.networking.NetworkSendResult;

/** 当前 Play 会话。旧实例断开或重新配置后失效。 */
public interface ClientNetworking {
    <T> NetworkSendResult send(NetworkMessage<T> message, T value);
    boolean isCurrent();
}
