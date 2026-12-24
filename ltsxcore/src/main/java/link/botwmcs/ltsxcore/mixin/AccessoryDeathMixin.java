package link.botwmcs.ltsxcore.mixin;

import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class AccessoryDeathMixin {
    @Inject(method = "dropEquipment", at = @At("HEAD"))
    private void ltsxcore$cosmeticDrops(ServerLevel level, CallbackInfo ci) {
        TrinketsBridge.dropCosmetics((LivingEntity) (Object) this, level);
    }
}
