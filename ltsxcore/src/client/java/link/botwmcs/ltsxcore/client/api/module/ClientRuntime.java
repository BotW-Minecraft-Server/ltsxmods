package link.botwmcs.ltsxcore.client.api.module;

import link.botwmcs.ltsxcore.client.api.accessory.ClientAccessories;
import link.botwmcs.ltsxcore.client.api.chat.ClientChat;
import link.botwmcs.ltsxcore.client.api.networking.ClientNetworking;

/** 一次 Play 连接的上下文。仅在客户端线程使用，断线或重新配置后不能再操作新会话。 */
public interface ClientRuntime {
    boolean isCurrent();

    ClientAccessories accessories();

    /** 当前会话的本地聊天历史。会话失效或 GUI 不可用时抛出 IllegalStateException。 */
    ClientChat chat();

    /** 当前会话的上行通道。失效后发送返回 DISCONNECTED。 */
    ClientNetworking networking();
}
