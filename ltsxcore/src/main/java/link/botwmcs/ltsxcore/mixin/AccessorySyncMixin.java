package link.botwmcs.ltsxcore.mixin;

import eu.pb4.trinkets.impl.TrinketInventoryMenu;
import eu.pb4.trinkets.impl.payload.SyncInventoryPayload;
import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

/** Updated sends both layers to trackers, but the owner's vanilla menu syncs only the selected layer. */
@Mixin(ServerChunkCache.class)
abstract class AccessorySyncMixin {
    @Inject(method = "sendToTrackingPlayers", at = @At("HEAD"))
    private void ltsxcore$hiddenLayer(Entity entity, Packet<?> packet, CallbackInfo ci) {
        if (!(entity instanceof ServerPlayer player)
                || !(packet instanceof ClientboundCustomPayloadPacket custom)
                || !(custom.payload() instanceof SyncInventoryPayload delta)) return;
        boolean cosmetic = ((TrinketInventoryMenu) player.inventoryMenu).trinkets$isCosmeticMode();
        var updates = new HashMap<>(delta.contentUpdates());
        updates.keySet().removeIf(ref -> ref.cosmetic() == cosmetic
                || TrinketsBridge.position(ref.slot(), ref.index(), ref.cosmetic()) == null);
        if (!updates.isEmpty()) {
            player.connection.send(new ClientboundCustomPayloadPacket(
                    new SyncInventoryPayload(player.getId(), updates, Map.of(), Map.of())));
        }
    }
}
