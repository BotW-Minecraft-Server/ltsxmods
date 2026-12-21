package link.botwmcs.ltsxcore.api.networking;

/** 仅在本模块的 register 回调中声明 Play 消息，两端都要加载。 */
@FunctionalInterface
public interface NetworkRegistration {
    void register(NetworkMessage<?> message);
}
