package link.botwmcs.ltsxcore.mixin;

import eu.pb4.trinkets.impl.TrinketInventoryImpl;
import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Refresh identity after a silent copy (including rebuild and rollback). Never emit events here. */
@Mixin(TrinketInventoryImpl.class)
abstract class AccessoryInventoryMixin {
    @Inject(method = "setItem", at = @At("RETURN"))
    private void ltsxcore$written(int index, ItemStack stack, CallbackInfo ci) {
        if (!stack.isEmpty()) {
            TrinketsBridge.rebindCopy(((TrinketInventoryImpl) (Object) this).getSlotAccess(index), stack);
        }
    }

    @Inject(method = "setCosmeticItem", at = @At("RETURN"))
    private void ltsxcore$cosmeticWritten(int index, ItemStack stack, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValueZ() && !stack.isEmpty()) {
            TrinketsBridge.rebindCopy(((TrinketInventoryImpl) (Object) this).getCosmeticSlotAccess(index), stack);
        }
    }
}
