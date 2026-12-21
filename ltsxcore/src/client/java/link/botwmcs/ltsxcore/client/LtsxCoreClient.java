package link.botwmcs.ltsxcore.client;

import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.client.api.chat.LtsxChatSuggestions;
import link.botwmcs.ltsxcore.client.chat.ClientChatSession;
import link.botwmcs.ltsxcore.client.gui.FormattingSuggestion;
import link.botwmcs.ltsxcore.connection.ReleaseHandshake;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;

public final class LtsxCoreClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientChatSession.register();
        LtsxChatSuggestions.register(FormattingSuggestion::suggest, FormattingSuggestion::drawIcon);
        String releaseId = LtsxCore.releaseId();
        boolean registered = ClientConfigurationNetworking.registerGlobalReceiver(ReleaseHandshake.Request.TYPE,
                (request, context) -> context.responseSender().sendPacket(
                        new ReleaseHandshake.Reply(request.requestId(), releaseId)));
        if (!registered) {
            throw new IllegalStateException("Duplicate LTSX release request handler");
        }
    }
}
