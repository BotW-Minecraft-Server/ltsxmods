package link.botwmcs.ltsxcore.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.impl.slots.SurvivalTrinketSlot;
import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Validate and observe writes on the layer actually selected in the native menu. */
@Mixin(SurvivalTrinketSlot.class)
abstract class AccessoryMenuMixin {
    @ModifyExpressionValue(method = {"mayPlace", "mayPickup"}, at = @At(value = "FIELD",
            target = "Leu/pb4/trinkets/impl/slots/SurvivalTrinketSlot;ref:Leu/pb4/trinkets/api/TrinketSlotAccess;"))
    private TrinketSlotAccess ltsxcore$layer(TrinketSlotAccess ref) {
        if (((SurvivalTrinketSlot) (Object) this).isDecorativeMode()
                && TrinketsBridge.position(ref.slotType().getId(), ref.index(), true) != null) {
            return ref.inventory().getCosmeticSlotAccess(ref.index());
        }
        return ref;
    }

    // A hotbar swap of equal items, or several clicks in one tick, can leave no equipment delta.
    @Inject(method = "setByPlayer(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("RETURN"))
    private void ltsxcore$afterPlayerSet(ItemStack next, ItemStack previous, CallbackInfo ci) {
        if (next == previous) return;
        var slot = (SurvivalTrinketSlot) (Object) this;
        var ref = ltsxcore$layer(slot.getAccess());
        if (ref != null && ref.get() == next) TrinketsBridge.menuChanged(slot.getOwner(), ref, previous);
    }
}
