package link.botwmcs.ltsxcore.client;

import link.botwmcs.ltsxcore.client.networking.ClientNetworkSession;
import link.botwmcs.ltsxcore.client.api.chat.LtsxChatSuggestions;
import link.botwmcs.ltsxcore.client.chat.ClientChatSession;
import link.botwmcs.ltsxcore.client.gui.FormattingSuggestion;
import net.fabricmc.api.ClientModInitializer;

public final class LtsxCoreClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientChatSession.register();
        LtsxChatSuggestions.register(FormattingSuggestion::suggest, FormattingSuggestion::drawIcon);
        ClientNetworkSession.install(ClientChatSession::join, ClientChatSession::disconnect);
    }
}
