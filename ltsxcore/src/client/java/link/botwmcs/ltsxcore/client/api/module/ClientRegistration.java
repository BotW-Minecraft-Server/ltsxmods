package link.botwmcs.ltsxcore.client.api.module;

import link.botwmcs.ltsxcore.client.api.accessory.ClientAccessoryRegistration;
import link.botwmcs.ltsxcore.client.api.chat.ClientChatRegistration;
import link.botwmcs.ltsxcore.client.api.networking.ClientNetworkRegistration;

/** 仅在当前模块的 LtsxClient.register 回调中可用。所有登记项在客户端进程内有效。 */
public interface ClientRegistration {
    ClientAccessoryRegistration accessories();
    ClientChatRegistration chat();
    ClientNetworkRegistration networking();
}
