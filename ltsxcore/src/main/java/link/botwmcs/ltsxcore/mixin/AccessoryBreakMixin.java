package link.botwmcs.ltsxcore.mixin;

import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketsApi;
import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Updated's onBreak item callback is a client effect. Observe the server break notification separately. */
@Mixin(TrinketsApi.class)
abstract class AccessoryBreakMixin {
    @Inject(method = "onTrinketBroken", at = @At("RETURN"))
    private static void ltsxcore$broken(ItemStack stack, TrinketSlotAccess ref, LivingEntity wearer, CallbackInfo ci) {
        TrinketsBridge.broken(wearer, ref);
    }
}
