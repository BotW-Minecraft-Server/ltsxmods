package link.botwmcs.ltsxcore.client.api.module;

import java.util.Optional;
import java.util.function.Consumer;
import link.botwmcs.ltsxcore.client.api.chat.ClientChat;
import link.botwmcs.ltsxcore.client.gui.components.LtsxChatComponent;
import link.botwmcs.ltsxcore.client.module.ClientRegistrations;
import link.botwmcs.ltsxcore.client.networking.ClientNetworkSession;

/** 客户端公共入口。注册按模组归属，运行时按当前 Play 连接隔离。 */
public final class LtsxClient {
    private LtsxClient() {}

    /** 每个模组在 Fabric onInitializeClient 中调用一次。模块标识只用于声明校验，不授予权限。 */
    public static void register(String moduleId, Consumer<ClientRegistration> callback) {
        ClientRegistrations.register(moduleId, callback);
    }

    /** 在客户端线程获取当前 Play 会话，尚未进入或连接已失效时为空。 */
    public static Optional<ClientRuntime> current() {
        return ClientNetworkSession.current();
    }

    /** 只访问本地历史，无需联网。错误线程、GUI 不可用或跨会话使用时抛出 IllegalStateException。 */
    public static ClientChat chat() {
        return LtsxChatComponent.get().view();
    }
}
