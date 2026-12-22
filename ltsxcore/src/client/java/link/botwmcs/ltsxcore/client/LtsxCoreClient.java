package link.botwmcs.ltsxcore.client;

import link.botwmcs.ltsxcore.client.networking.ClientNetworkSession;
import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.client.api.module.LtsxClient;
import link.botwmcs.ltsxcore.client.chat.ClientChatSession;
import link.botwmcs.ltsxcore.client.gui.FormattingSuggestion;
import net.fabricmc.api.ClientModInitializer;

public final class LtsxCoreClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LtsxClient.register(LtsxCore.MOD_ID, registration -> {
            ClientChatSession.register(registration.networking());
            registration.chat().registerSuggestion(FormattingSuggestion::suggest, FormattingSuggestion::drawIcon);
        });
        ClientNetworkSession.install(ClientChatSession::join, ClientChatSession::disconnect);
    }
}
