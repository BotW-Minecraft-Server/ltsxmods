package link.botwmcs.ltsxcore.networking;

import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.module.ModuleManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class FabricNetwork {
    private FabricNetwork() {}

    public static void install(ModuleManager modules, String releaseId) {
        ConfigurationNetwork.install(modules, releaseId);
        for (var message : modules.registry().messages()) {
            var type = new CustomPacketPayload.Type<WirePayload>(message.id());
            boolean up = message.direction() == NetworkMessage.Direction.C2S;
            var registry = up ? PayloadTypeRegistry.serverboundPlay() : PayloadTypeRegistry.clientboundPlay();
            registry.register(type, WirePayload.codec(message));
            if (up && !ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> {
                try {
                    var session = modules.networking(context.server());
                    if (session != null && context.responseSender() == ServerPlayNetworking.getSender(context.player())) {
                        session.receive(context.player(), message, payload);
                    }
                } finally {
                    payload.received();
                }
            })) throw new IllegalStateException("Duplicate receiver " + message.id());
        }
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            var session = modules.networking(server);
            if (session != null) session.join(listener);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> server.execute(() -> {
            if (!server.isStopped()) {
                var session = modules.networking(server);
                if (session != null) session.disconnect(listener);
            }
        }));
    }
}
